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
    /** Always ends in `/`, so relative paths append cleanly. */
    val base get() = if (url.endsWith("/")) url else "$url/"
}

data class SyncResult(
    val pulled: Int = 0,
    val pushed: Int = 0,
    val deleted: Int = 0,
    val error: String? = null,
) {
    fun summary() = error?.let { "Sync failed: $it" }
        ?: "Synced — $pulled in, $pushed out, $deleted removed"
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
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val auth = Credentials.basic(config.user, config.password)

    fun test(): String? = try {
        propfind("notes/").let { null }
    } catch (e: Exception) {
        e.message ?: e.toString()
    }

    fun run(): SyncResult = try {
        reconcile()
    } catch (e: Exception) {
        SyncResult(error = e.message ?: e.toString())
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
        val remotePaths = listNoteFiles()
        var pulled = 0
        // id → (remote path, remote updatedAt); every remote file is fetched
        // exactly once, and the push below reuses what the pull already read.
        val remote = HashMap<String, Pair<String, Long>>()
        for (path in remotePaths) {
            val note = runCatching { Note.fromJson(Json.parseToJsonElement(get(path)).jsonObject) }
                .getOrNull() ?: continue
            if (note.id in deadIds) continue
            remote[note.id] = path to note.updatedAt
            val here = local[note.id]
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
            pushed++
        }
        return SyncResult(pulled, pushed, deleted)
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

    /** Note JSON paths, one folder level deep (MAP.md §1). */
    private fun listNoteFiles(): List<String> {
        val top = propfind("notes/")
        val files = top.filter { it.endsWith(".json") && it != "notes/${Store.DELETIONS}" }
        val folders = top.filter { it.endsWith("/") && it != "notes/" }
        return files + folders.flatMap { f ->
            propfind(f).filter { it.endsWith(".json") && it != "notes/${Store.DELETIONS}" }
        }
    }

    /** Depth-1 listing, returned as vault-relative paths. */
    private fun propfind(path: String): List<String> {
        val req = Request.Builder()
            .url(config.base + path)
            .header("Authorization", auth)
            .header("Depth", "1")
            .method("PROPFIND", "".toRequestBody(XML))
            .build()
        val body = http.newCall(req).execute().use { r -> ok(r).body?.string().orEmpty() }
        val basePath = URI(config.base).path.trimEnd('/')
        // Href, whatever namespace prefix the server picked.
        return Regex("<[^>]*href>([^<]*)</[^>]*href>", RegexOption.IGNORE_CASE)
            .findAll(body)
            .map { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") }
            .map { it.removePrefix(basePath).trimStart('/') }
            .filter { it.isNotEmpty() && it != path }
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
