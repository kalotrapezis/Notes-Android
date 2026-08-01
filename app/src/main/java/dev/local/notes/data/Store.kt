package dev.local.notes.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.UUID

/**
 * The vault on disk (MAP.md §1). `notes/` is the master, `notes-md/` a derived
 * mirror; folders are exactly one directory level deep. There is no database —
 * a second store would be a second source of truth, and the desktop writes
 * straight into these same files.
 */
class Store(val root: File, val deviceId: String) {

    /**
     * Whether to also write `notes-md/`. Off saves half the writes; the JSON
     * master is unaffected either way, so sync never depends on it.
     */
    var mirrorEnabled: Boolean = true

    val notesDir = File(root, "notes")
    val mirrorDir = File(root, "notes-md")
    private val json = Json { prettyPrint = true }

    init {
        notesDir.mkdirs()
        mirrorDir.mkdirs()
    }

    // --- reading -----------------------------------------------------------

    /**
     * Every note, one folder level deep. A bad file is skipped, not fatal.
     *
     * Ids are deduplicated, newest write winning: the same id can legitimately
     * land in two folders when both devices move a note at once, and a repeated
     * id used to crash the list outright.
     */
    fun loadAll(): List<Note> = jsonFiles()
        .mapNotNull { f ->
            runCatching { Note.fromJson(Json.parseToJsonElement(f.readText()).jsonObject) }
                .getOrNull()
                ?.let { n -> if (n.folderName == folderOf(f)) n else n.copy(folderName = folderOf(f)) }
        }
        .groupBy { it.id }
        .map { (_, copies) -> copies.maxBy { it.updatedAt } }

    fun folders(): List<String> =
        (notesDir.listFiles() ?: emptyArray()).filter { it.isDirectory }.map { it.name }.sorted()

    /** Distinct labels across everything but trash (archived included), with counts. */
    fun tagCounts(notes: List<Note>): Map<String, Int> {
        val counts = sortedMapOf<String, Int>()
        notes.filterNot { it.isTrashed }.forEach { n ->
            n.labels.orEmpty().forEach { counts[it] = (counts[it] ?: 0) + 1 }
        }
        return counts
    }

    // --- writing -----------------------------------------------------------

    fun save(note: Note) {
        // The note may have moved folder or been retitled, which changes both
        // paths; clear the old ones first or the vault grows duplicates.
        findJson(note.id)?.let { old ->
            mirrorFor(old)?.delete()
            if (old != jsonFile(note)) old.delete()
        }
        val target = jsonFile(note)
        target.parentFile?.mkdirs()
        writeAtomic(target, json.encodeToString(JsonObject.serializer(), note.toJson()))

        if (mirrorEnabled) {
            val mirror = File(dirFor(mirrorDir, note.folderName), note.markdownFilename())
            mirror.parentFile?.mkdirs()
            writeAtomic(mirror, note.toMarkdown())
        }
    }

    /** Hard delete plus a tombstone, so the other device cannot resurrect it. */
    fun delete(note: Note) {
        findJson(note.id)?.let { f -> mirrorFor(f)?.delete(); f.delete() }
        recordDeletion(note.id)
        note.folderName?.let { pruneFolderIfEmpty(it) }
    }

    fun recordDeletion(id: String) {
        val file = File(notesDir, DELETIONS)
        val existing = runCatching { (Json.parseToJsonElement(file.readText()) as JsonArray).toList() }
            .getOrDefault(emptyList())
        val entry = JsonObject(
            mapOf(
                "id" to JsonPrimitive(id),
                "deletedAt" to JsonPrimitive(System.currentTimeMillis()),
                "deviceId" to JsonPrimitive(deviceId),
            )
        )
        writeAtomic(file, json.encodeToString(JsonArray.serializer(), JsonArray(existing + entry)))
    }

    fun deletedIds(): Set<String> = runCatching {
        (Json.parseToJsonElement(File(notesDir, DELETIONS).readText()) as JsonArray)
            .mapNotNull { (it.jsonObject["id"] as? JsonPrimitive)?.content }
            .toSet()
    }.getOrDefault(emptySet())

    // --- folders -----------------------------------------------------------

    fun createFolder(name: String) {
        File(notesDir, name).mkdirs()
        File(mirrorDir, name).mkdirs()
    }

    fun moveNote(note: Note, folder: String?): Note {
        val moved = note.copy(folderName = folder, updatedAt = System.currentTimeMillis())
        val from = note.folderName
        save(moved)
        if (from != null && from != folder) pruneFolderIfEmpty(from)
        return moved
    }

    /** Deleting a folder keeps its notes — they move back to the top level. */
    fun deleteFolder(name: String) {
        loadAll().filter { it.folderName == name }.forEach { moveNote(it, null) }
        File(notesDir, name).deleteRecursively()
        File(mirrorDir, name).deleteRecursively()
    }

    fun pruneFolderIfEmpty(name: String) {
        val dir = File(notesDir, name)
        if (dir.isDirectory && dir.listFiles().orEmpty().none { it.name.endsWith(".json") }) {
            dir.deleteRecursively()
            File(mirrorDir, name).deleteRecursively()
        }
    }

    // --- trash / tags ------------------------------------------------------

    /** Bytes on disk, for the storage screen. */
    fun vaultSize(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun emptyTrash() = loadAll().filter { it.isTrashed }.forEach { delete(it) }

    /** Hard-deletes trash older than [days]. `0` keeps it forever. */
    fun sweepTrash(days: Int, now: Long = System.currentTimeMillis()) {
        if (days <= 0) return
        val cutoff = now - days * 86_400_000L
        loadAll().filter { (it.trashedAt ?: Long.MAX_VALUE) < cutoff }.forEach { delete(it) }
    }

    /** Strips a label from every note; the notes themselves are kept. */
    fun deleteTag(tag: String) {
        loadAll().filter { it.labels.orEmpty().contains(tag) }.forEach { n ->
            val left = n.labels.orEmpty() - tag
            save(n.copy(labels = left.ifEmpty { null }, updatedAt = System.currentTimeMillis()))
        }
    }

    // --- paths -------------------------------------------------------------

    private fun jsonFiles(): List<File> {
        val top = (notesDir.listFiles() ?: emptyArray())
        val nested = top.filter { it.isDirectory }.flatMap { (it.listFiles() ?: emptyArray()).toList() }
        return (top + nested).filter { it.isFile && it.name.endsWith(".json") && it.name != DELETIONS }
    }

    private fun findJson(id: String) = jsonFiles().firstOrNull { it.name == "$id.json" }

    private fun folderOf(f: File): String? =
        f.parentFile?.takeIf { it.name != notesDir.name }?.name

    private fun jsonFile(note: Note) = File(dirFor(notesDir, note.folderName), "${note.id}.json")

    private fun dirFor(base: File, folder: String?) = if (folder == null) base else File(base, folder)

    /** The mirror belonging to an on-disk JSON file, found by its id in the frontmatter. */
    private fun mirrorFor(jsonFile: File): File? {
        val id = jsonFile.name.removeSuffix(".json")
        val dir = File(mirrorDir, folderOf(jsonFile) ?: "").takeIf { it.isDirectory } ?: mirrorDir
        return (dir.listFiles() ?: emptyArray())
            .firstOrNull { it.isFile && it.name.endsWith(".md") && it.useLines { l -> l.any { it == "id: $id" } } }
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    companion object {
        const val DELETIONS = "deletions.json"

        /** Stable per-install id, generated once. */
        fun deviceId(dir: File): String {
            val f = File(dir, "device_id")
            if (!f.exists()) f.writeText(UUID.randomUUID().toString().take(8))
            return f.readText().trim()
        }
    }
}
