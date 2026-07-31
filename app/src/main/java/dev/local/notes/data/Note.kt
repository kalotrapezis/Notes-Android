package dev.local.notes.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.text.BreakIterator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * The note model, kept field-for-field compatible with the desktop app's
 * `notes/<uuid>.json` (see MAP.md §1).
 *
 * Hand-rolled JSON instead of `@Serializable`: two apps share these files, so
 * unknown keys must survive a round trip byte-for-byte and optional fields must
 * be *omitted* rather than written as null. Both are one line each here and a
 * custom serializer either way.
 */
enum class NoteType { TEXT, CHECKLIST }

enum class SyncStatus { LOCAL_ONLY, SYNCED, PENDING, CONFLICT }

data class ChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val isChecked: Boolean = false,
    val order: Int = 0,
    val originalOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val indentationLevel: Int = 0,
) {
    fun toJson(): JsonObject = JsonObject(
        mapOf(
            "id" to JsonPrimitive(id),
            "text" to JsonPrimitive(text),
            "isChecked" to JsonPrimitive(isChecked),
            "order" to JsonPrimitive(order),
            "originalOrder" to JsonPrimitive(originalOrder),
            "createdAt" to JsonPrimitive(createdAt),
            "indentationLevel" to JsonPrimitive(indentationLevel),
        )
    )

    companion object {
        fun fromJson(o: JsonObject) = ChecklistItem(
            id = o.str("id") ?: UUID.randomUUID().toString(),
            text = o.str("text") ?: "",
            isChecked = o.bool("isChecked") ?: false,
            order = o.long("order")?.toInt() ?: 0,
            originalOrder = o.long("originalOrder")?.toInt() ?: 0,
            createdAt = o.long("createdAt") ?: System.currentTimeMillis(),
            indentationLevel = o.long("indentationLevel")?.toInt() ?: 0,
        )
    }
}

data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deviceId: String = "",
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val noteType: NoteType = NoteType.TEXT,
    val checklistItems: List<ChecklistItem>? = null,
    val checklistSortOption: String? = null,
    val importedAt: Long? = null,
    val labels: List<String>? = null,
    val color: String? = null,
    val isPinned: Boolean = false,
    val folderName: String? = null,
    val trashedAt: Long? = null,
    val archivedAt: Long? = null,
    /** Every key this build does not model, written back untouched. */
    val extra: Map<String, JsonElement> = emptyMap(),
) {
    val isTrashed get() = trashedAt != null
    val isArchived get() = archivedAt != null

    fun toJson(): JsonObject {
        val m = LinkedHashMap<String, JsonElement>(extra)
        m["id"] = JsonPrimitive(id)
        m["title"] = JsonPrimitive(title)
        m["content"] = JsonPrimitive(content)
        m["createdAt"] = JsonPrimitive(createdAt)
        m["updatedAt"] = JsonPrimitive(updatedAt)
        m["deviceId"] = JsonPrimitive(deviceId)
        m["syncStatus"] = JsonPrimitive(syncStatus.name)
        m["noteType"] = JsonPrimitive(noteType.name)
        m["isPinned"] = JsonPrimitive(isPinned)
        // Optional keys: present only when set, matching the desktop's
        // skip_serializing_if. A written null would be a new value, not absence.
        m.put("checklistItems", checklistItems?.let { items -> JsonArrayOf(items.map { it.toJson() }) })
        m.put("checklistSortOption", checklistSortOption?.let { JsonPrimitive(it) })
        m.put("importedAt", importedAt?.let { JsonPrimitive(it) })
        m.put("labels", labels?.let { l -> JsonArrayOf(l.map { JsonPrimitive(it) }) })
        m.put("color", color?.let { JsonPrimitive(it) })
        m.put("folderName", folderName?.let { JsonPrimitive(it) })
        m.put("trashedAt", trashedAt?.let { JsonPrimitive(it) })
        m.put("archivedAt", archivedAt?.let { JsonPrimitive(it) })
        return JsonObject(m)
    }

    /** List-row subtitle: up to 3 lines, or 3 checklist items with a `+N more`. */
    fun preview(): String {
        if (noteType == NoteType.CHECKLIST && checklistItems != null) {
            val sorted = checklistItems.sortedBy { it.order }
            val shown = sorted.take(3).joinToString("\n") {
                "${if (it.isChecked) "☑" else "☐"} ${it.text.trim()}"
            }
            return if (sorted.size > 3) "$shown\n+${sorted.size - 3} more" else shown
        }
        val joined = content.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString("\n")
        return if (joined.length > 160) joined.take(160) + "…" else joined
    }

    /**
     * The `notes-md/` mirror. Byte-compatible with the desktop's `to_markdown`
     * (MAP.md §1) — key order fixed, optional keys only when set, `archived` an
     * epoch-ms number rather than a boolean.
     */
    fun toMarkdown(): String {
        val h = StringBuilder()
        h.append("---\nid: ").append(id)
            .append("\ncreated: ").append(iso8601(createdAt))
            .append("\nupdated: ").append(iso8601(updatedAt))
            .append("\ndevice: ").append(deviceId)
            .append("\ntype: ").append(if (noteType == NoteType.TEXT) "text" else "checklist")
        if (noteType == NoteType.CHECKLIST) checklistSortOption?.let { h.append("\nsort: ").append(it) }
        importedAt?.let { h.append("\nimported: ").append(it) }
        labels?.takeIf { it.isNotEmpty() }?.let { h.append("\nlabels: [").append(it.joinToString(", ")).append("]") }
        color?.let { h.append("\ncolor: \"").append(it).append("\"") }
        if (isPinned) h.append("\npinned: true")
        folderName?.let { h.append("\nfolder: \"").append(it).append("\"") }
        archivedAt?.let { h.append("\narchived: ").append(it) }
        h.append("\n---\n\n# ").append(title)

        val body = if (noteType == NoteType.CHECKLIST && checklistItems != null) {
            checklistItems.sortedBy { it.order }.joinToString("\n") {
                // Extra lines of a multiline item become indented list
                // continuations; the importer folds them back into one item.
                "- [${if (it.isChecked) "x" else " "}] ${it.text.replace("\n", "\n  ")}"
            }
        } else content

        return if (body.isBlank()) "$h\n" else "$h\n\n$body"
    }

    /**
     * Mirror filename. Keeps letters and digits of ANY script — an ASCII-only
     * filter once collapsed 110 of 161 real Greek titles to `<uuid>.md` — drops
     * emoji, symbols and path-hostile characters, and caps at 200 bytes so a
     * paragraph-length "title" cannot blow the 255-byte filesystem limit.
     */
    fun markdownFilename(): String {
        val cleaned = title.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' || it == '.' }
            .replace(Regex("\\s+"), " ")
            .trim()
        val base = if (cleaned.isEmpty()) id else cleaned.truncateBytes(200)
        return "$base.md"
    }

    /**
     * One-time checklist re-sort mirroring the desktop and upstream Android:
     * the chosen order is written into `order` AND `originalOrder` (0..n), so it
     * becomes the new manual baseline both apps display. Stable over the current
     * display order; an unknown option falls back to MANUAL.
     */
    fun sortChecklist(option: String): Note {
        val items = checklistItems ?: return this
        val current = items.sortedBy { it.order }
        val sorted = when (option) {
            "ALPHABETICAL_ASC" -> current.sortedBy { it.text.lowercase() }
            "ALPHABETICAL_DESC" -> current.sortedByDescending { it.text.lowercase() }
            "UNCHECKED_FIRST" -> current.sortedBy { it.isChecked }
            "CHECKED_FIRST" -> current.sortedByDescending { it.isChecked }
            "CREATION_DATE" -> current.sortedBy { it.createdAt }
            "CREATION_DATE_DESC" -> current.sortedByDescending { it.createdAt }
            else -> current.sortedBy { it.originalOrder }
        }
        return copy(
            checklistItems = sorted.mapIndexed { i, item -> item.copy(order = i, originalOrder = i) },
            checklistSortOption = option,
        )
    }

    companion object {
        fun fromJson(o: JsonObject): Note {
            val known = setOf(
                "id", "title", "content", "createdAt", "updatedAt", "deviceId", "syncStatus",
                "noteType", "checklistItems", "checklistSortOption", "importedAt", "labels",
                "color", "isPinned", "folderName", "trashedAt", "archivedAt",
            )
            return Note(
                id = o.str("id") ?: UUID.randomUUID().toString(),
                title = o.str("title") ?: "",
                content = o.str("content") ?: "",
                createdAt = o.long("createdAt") ?: System.currentTimeMillis(),
                updatedAt = o.long("updatedAt") ?: System.currentTimeMillis(),
                deviceId = o.str("deviceId") ?: "",
                syncStatus = runCatching { SyncStatus.valueOf(o.str("syncStatus")!!) }.getOrDefault(SyncStatus.LOCAL_ONLY),
                noteType = runCatching { NoteType.valueOf(o.str("noteType")!!) }.getOrDefault(NoteType.TEXT),
                checklistItems = (o["checklistItems"] as? kotlinx.serialization.json.JsonArray)
                    ?.map { ChecklistItem.fromJson(it.jsonObject) },
                checklistSortOption = o.str("checklistSortOption"),
                importedAt = o.long("importedAt"),
                labels = (o["labels"] as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull },
                color = o.str("color"),
                isPinned = o.bool("isPinned") ?: false,
                folderName = o.str("folderName"),
                trashedAt = o.long("trashedAt"),
                archivedAt = o.long("archivedAt"),
                extra = o.filterKeys { it !in known },
            )
        }
    }
}

/**
 * Case-insensitive match over title, body, checklist items and labels. EVERY
 * whitespace-separated term must match somewhere, so more words narrow the
 * result. Lowercasing is Unicode-aware — these notes are largely Greek.
 */
fun Note.matches(query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    val haystack = buildString {
        append(title.lowercase()).append('\n').append(content.lowercase())
        checklistItems?.forEach { append('\n').append(it.text.lowercase()) }
        labels?.forEach { append('\n').append(it.lowercase()) }
    }
    return q.split(Regex("\\s+")).all { haystack.contains(it.lowercase()) }
}

/** Luminance test picking dark or light row text over a note's colour. */
fun isLightColor(hex: String): Boolean {
    val h = hex.removePrefix("#")
    if (h.length < 6) return true
    val r = h.substring(0, 2).toInt(16)
    val g = h.substring(2, 4).toInt(16)
    val b = h.substring(4, 6).toInt(16)
    return (0.299 * r + 0.587 * g + 0.114 * b) > 150
}

/** "3 mins ago" — the list-row timestamp. */
fun relativeTime(millis: Long, now: Long = System.currentTimeMillis()): String {
    val s = (now - millis) / 1000
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min${if (s / 60 == 1L) "" else "s"} ago"
        s < 86_400 -> "${s / 3600} hour${if (s / 3600 == 1L) "" else "s"} ago"
        s < 604_800 -> "${s / 86_400} day${if (s / 86_400 == 1L) "" else "s"} ago"
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

fun iso8601(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(millis))

/**
 * The rail's glyph for a folder or tag: its emoji if the name has one ANYWHERE,
 * else the first letter uppercased (MAP.md §8).
 *
 * Not just the leading cluster — real folder names here read `Ιατρικά 🩺`, with
 * the emoji trailing, and taking the first character turned every one of them
 * into an indistinguishable Greek letter.
 */
fun glyphFor(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "•"

    // Grapheme clusters, not chars: 📚 is a surrogate pair and 👨‍👩‍👦 a ZWJ sequence.
    val it = BreakIterator.getCharacterInstance()
    it.setText(trimmed)
    var start = 0
    var end = it.next()
    var first: String? = null
    while (end != BreakIterator.DONE) {
        var stop = end
        // The JVM's BreakIterator splits ZWJ emoji (👨‍👩‍👦 → three clusters) while
        // Android's ICU does not; join them by hand so both agree. Also swallows
        // a trailing variation selector (🛍️ = 🛍 + U+FE0F).
        while (stop < trimmed.length && (trimmed[stop] == ZWJ || trimmed[stop] == VARIATION_SELECTOR)) {
            val joined = trimmed[stop] == ZWJ
            stop++
            if (joined && stop < trimmed.length) stop += Character.charCount(trimmed.codePointAt(stop))
        }
        val cluster = trimmed.substring(start, stop)
        if (isPictographic(cluster.codePointAt(0))) return cluster
        if (first == null && Character.isLetterOrDigit(cluster.codePointAt(0))) first = cluster
        start = stop
        it.setText(trimmed)
        end = if (stop >= trimmed.length) BreakIterator.DONE else it.following(stop)
    }
    // Locale.ROOT, or a Turkish phone renders a Greek folder's initial wrong.
    return first?.uppercase(Locale.ROOT) ?: "•"
}

private fun isPictographic(cp: Int): Boolean =
    Character.getType(cp) == Character.OTHER_SYMBOL.toInt() ||
        cp in 0x1F000..0x1FAFF ||
        cp in 0x2600..0x27BF

private const val ZWJ = '\u200D'
private const val VARIATION_SELECTOR = '\uFE0F'

private fun String.truncateBytes(max: Int): String {
    var s = this
    while (s.toByteArray().size > max) s = s.substring(0, s.length - 1)
    return s.trim()
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull

@Suppress("FunctionName")
private fun JsonArrayOf(items: List<JsonElement>) = kotlinx.serialization.json.JsonArray(items)

/** Puts when non-null, removes otherwise — an unset optional must be absent. */
private fun MutableMap<String, JsonElement>.put(key: String, value: JsonElement?) {
    if (value == null) remove(key) else this[key] = value
}
