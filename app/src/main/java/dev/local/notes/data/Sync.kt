package dev.local.notes.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

data class ServerConfig(val url: String, val user: String, val password: String) {
    val configured get() = url.isNotBlank()

    /**
     * The address as typed, made usable: a bare `192.168.1.14` becomes
     * `http://192.168.1.14/` — people type the IP off the desktop's screen, not
     * a URL. Always ends in `/` so relative paths append cleanly.
     */
    val base: String
        get() {
            val trimmed = url.trim()
            val withScheme = if (trimmed.contains("://")) trimmed else "http://$trimmed"
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }

    /**
     * What is obviously wrong before a single packet is sent. A missing port is
     * the common one — the desktop serves on a generated port, so there is no
     * sane default to assume, and without it this would sit on :80 and time out.
     */
    fun problem(): String? {
        val host = base.removePrefix("http://").removePrefix("https://").substringBefore("/")
        return when {
            host.isEmpty() -> "Enter the address the desktop shows in Settings → Server."
            !host.contains(":") ->
                "No port in the address. The desktop shows it in Settings → Server — " +
                    "try ${base.trimEnd('/')}:PORT/"
            host.substringAfterLast(":").toIntOrNull() == null -> "That port is not a number."
            else -> null
        }
    }
}

data class SyncResult(
    val pulled: Int = 0,
    val pushed: Int = 0,
    val deleted: Int = 0,
    val error: String? = null,
    /** Set when the sync fell back to another saved server. */
    val switchedTo: String? = null,
) {
    fun summary() = when {
        error != null -> error
        switchedTo != null -> "Switched to \"$switchedTo\" — $pulled in, $pushed out"
        pulled + pushed + deleted == 0 -> "Everything synced"
        else -> "Synced — $pulled in, $pushed out, $deleted removed"
    }
}

/**
 * WebDAV client for the desktop app's embedded server (MAP.md §5).
 *
 * A full reconcile every run, not an outbox: last-write-wins on `updatedAt`
 * means the vaults converge from whatever state each side is in, so an offline
 * queue would only be a second thing to get out of step. Deletes travel through
 * `deletions.json`, never through absence — a missing file is an unsynced file
 * until the ledger says otherwise.
 */
class WebDavSync(private val store: Store, private val config: ServerConfig) {

    private val http = OkHttpClient.Builder()
        // A desktop on the same Wi-Fi answers in milliseconds. Anything that
        // has not connected in two seconds is not there, and waiting longer
        // just holds the pen animation on screen.
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        // Off: otherwise a dead address is tried once per route (IPv6 then
        // IPv4, and again per DNS answer), multiplying that wait.
        .retryOnConnectionFailure(false)
        .build()

    private val auth = Credentials.basic(config.user, config.password)

    fun test(): String? = config.problem() ?: try {
        propfind("notes/").let { null }
    } catch (e: Exception) {
        friendly(e)
    }

    fun run(): SyncResult {
        config.problem()?.let { return SyncResult(error = it) }
        return try {
            reconcile()
        } catch (e: Exception) {
            SyncResult(error = friendly(e))
        }
    }

    /** Network exceptions name a class, not a cause; say what actually happened. */
    private fun friendly(e: Exception): String = when {
        e is java.net.SocketTimeoutException ->
            "No answer from ${config.base} — check the phone is on the same Wi-Fi and the desktop's server is running."
        e is java.net.ConnectException -> "Connection refused by ${config.base} — is the port right?"
        e is java.net.UnknownHostException -> "Cannot find that address."
        e.message?.contains("HTTP 401") == true -> "Wrong user or password."
        e.message?.contains("HTTP 404") == true -> "Server reached, but no notes folder there."
        else -> e.message ?: e.toString()
    }

    private fun reconcile(): SyncResult {
        mkcol("notes/")
        mkcol("notes-md/")

        // 1. Deletion ledgers merge first: a note deleted anywhere must not be
        //    pushed back up by the side that still has the file.
        val remoteLedger = fetchLedger()
        val localLedger = localLedger()
        val merged = (remoteLedger + localLedger).associateBy { it.first }
        val deadIds = merged.keys

        var deleted = 0
        store.loadAll().filter { it.id in deadIds }.forEach { note ->
            store.delete(note)
            deleted++
        }
        if (merged.size != remoteLedger.size) putLedger(merged.values.map { it.second })

        // 2. Remote → local for anything newer or unseen.
        val local = store.loadAll().associateBy { it.id }
        val entries = listNoteFiles()
        val seenStamps = loadStamps()
        val freshStamps = HashMap<String, String>()
        var pulled = 0
        // id → (remote path, remote updatedAt); the push below reuses whatever
        // the pull already knows, so no file is fetched twice.
        val remote = HashMap<String, Pair<String, Long>>()
        for (entry in entries) {
            val id = entry.path.substringAfterLast('/').removeSuffix(".json")
            val here = local[id]
            // Unchanged since the last successful sync, and we still hold it:
            // no reason to spend a request. Without this, opening the app
            // re-downloaded every note in the vault, every time.
            if (here != null && entry.modified.isNotEmpty() && seenStamps[entry.path] == entry.modified) {
                remote[id] = entry.path to here.updatedAt
                freshStamps[entry.path] = entry.modified
                continue
            }
            val note = runCatching { Note.fromJson(Json.parseToJsonElement(get(entry.path)).jsonObject) }
                .getOrNull() ?: continue
            if (note.id in deadIds) continue
            remote[note.id] = entry.path to note.updatedAt
            freshStamps[entry.path] = entry.modified
            if (here == null || note.updatedAt > here.updatedAt) {
                store.save(note.copy(syncStatus = SyncStatus.SYNCED))
                pulled++
            }
        }

        // 3. Local → remote for anything newer or unseen. Reloaded, because the
        //    pull above just rewrote part of the vault.
        var pushed = 0
        for (note in store.loadAll()) {
            if (note.id in deadIds) continue
            val (remotePath, remoteUpdated) = remote[note.id] ?: (null to 0L)
            if (remotePath != null && remoteUpdated >= note.updatedAt) continue

            note.folderName?.let { mkcol("notes/$it/"); mkcol("notes-md/$it/") }
            val dir = note.folderName?.let { "$it/" } ?: ""
            put("notes/$dir${note.id}.json", Json.encodeToString(JsonObject.serializer(), note.toJson()))
            put("notes-md/$dir${note.markdownFilename()}", note.toMarkdown())
            // A note that moved folder leaves a stale copy in the old one.
            if (remotePath != null && remotePath != "notes/$dir${note.id}.json") delete(remotePath)
            store.save(note.copy(syncStatus = SyncStatus.SYNCED))
            // Our own upload changes the server's mtime; drop the stamp so the
            // next run re-reads that one file rather than trusting a stale one.
            freshStamps.remove("notes/$dir${note.id}.json")
            pushed++
        }
        saveStamps(freshStamps)
        return SyncResult(pulled, pushed, deleted)
    }

    // --- what the server looked like last time ------------------------------

    private val stampFile get() = File(store.root, ".sync-stamps.json")

    private fun loadStamps(): Map<String, String> = runCatching {
        (Json.parseToJsonElement(stampFile.readText()) as JsonObject)
            .mapValues { (_, v) -> (v as JsonPrimitive).content }
    }.getOrDefault(emptyMap())

    private fun saveStamps(stamps: Map<String, String>) {
        runCatching {
            stampFile.writeText(
                Json.encodeToString(
                    JsonObject.serializer(),
                    JsonObject(stamps.mapValues { (_, v) -> JsonPrimitive(v) }),
                )
            )
        }
    }

    // --- ledger ------------------------------------------------------------

    private fun fetchLedger(): List<Pair<String, JsonObject>> = runCatching {
        (Json.parseToJsonElement(get("notes/${Store.DELETIONS}")) as JsonArray)
            .map { (it.jsonObject["id"] as JsonPrimitive).content to it.jsonObject }
    }.getOrDefault(emptyList())

    private fun localLedger(): List<Pair<String, JsonObject>> = runCatching {
        (Json.parseToJsonElement(File(store.notesDir, Store.DELETIONS).readText()) as JsonArray)
            .map { (it.jsonObject["id"] as JsonPrimitive).content to it.jsonObject }
    }.getOrDefault(emptyList())

    private fun putLedger(entries: List<JsonObject>) {
        val text = Json.encodeToString(JsonArray.serializer(), JsonArray(entries))
        File(store.notesDir, Store.DELETIONS).writeText(text)
        put("notes/${Store.DELETIONS}", text)
    }

    // --- WebDAV verbs ------------------------------------------------------

    /** One remote entry: its vault-relative path and the server's mtime, if given. */
    private data class Entry(val path: String, val modified: String)

    /** Note JSON files, one folder level deep (MAP.md §1). */
    private fun listNoteFiles(): List<Entry> {
        val top = propfind("notes/")
        val isNote = { e: Entry -> e.path.endsWith(".json") && e.path != "notes/${Store.DELETIONS}" }
        val folders = top.filter { it.path.endsWith("/") && it.path != "notes/" }
        return top.filter(isNote) + folders.flatMap { propfind(it.path).filter(isNote) }
    }

    /** Depth-1 listing, as vault-relative paths plus each entry's mtime. */
    private fun propfind(path: String): List<Entry> {
        val req = Request.Builder()
            .url(config.base + path)
            .header("Authorization", auth)
            .header("Depth", "1")
            .method("PROPFIND", "".toRequestBody(XML))
            .build()
        val body = http.newCall(req).execute().use { r -> ok(r).body?.string().orEmpty() }
        val basePath = URI(config.base).path.trimEnd('/')
        // Per <response> block, so an href keeps its own mtime. Namespace
        // prefixes vary by server, hence the wildcard element names.
        return Regex("<[^>]*response[^>]*>(.*?)</[^>]*response>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(body)
            .mapNotNull { block ->
                val inner = block.groupValues[1]
                val href = Regex("<[^>]*href>([^<]*)</[^>]*href>", RegexOption.IGNORE_CASE)
                    .find(inner)?.groupValues?.get(1) ?: return@mapNotNull null
                val modified = Regex("<[^>]*getlastmodified[^>]*>([^<]*)</[^>]*getlastmodified>", RegexOption.IGNORE_CASE)
                    .find(inner)?.groupValues?.get(1).orEmpty()
                val rel = java.net.URLDecoder.decode(href, "UTF-8").removePrefix(basePath).trimStart('/')
                if (rel.isEmpty() || rel == path) null else Entry(rel, modified)
            }
            .toList()
    }

    private fun get(path: String): String =
        http.newCall(authed(path).get().build()).execute().use { ok(it).body!!.string() }

    private fun put(path: String, text: String) {
        http.newCall(authed(path).put(text.toRequestBody(JSON_MIME)).build()).execute().use { ok(it) }
    }

    private fun delete(path: String) {
        runCatching { http.newCall(authed(path).delete().build()).execute().close() }
    }

    /** Idempotent: a 405 means the collection is already there. */
    private fun mkcol(path: String) {
        runCatching {
            http.newCall(authed(path).method("MKCOL", null).build()).execute().close()
        }
    }

    private fun authed(path: String) =
        Request.Builder().url(config.base + path).header("Authorization", auth)

    private fun ok(r: Response): Response {
        if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code} ${r.message} for ${r.request.url}")
        return r
    }

    private companion object {
        val XML = "application/xml".toMediaType()
        val JSON_MIME = "application/json".toMediaType()
    }
}
