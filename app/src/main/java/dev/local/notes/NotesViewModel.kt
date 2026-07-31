package dev.local.notes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.local.notes.data.Note
import dev.local.notes.data.NoteType
import dev.local.notes.data.ServerConfig
import dev.local.notes.data.Store
import dev.local.notes.data.WebDavSync
import dev.local.notes.data.matches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Filter {
    data object Home : Filter
    data object Pinned : Filter
    data object Archived : Filter
    data object Trash : Filter
    data class Folder(val name: String) : Filter
    data class Tag(val name: String) : Filter
}

enum class SortField { UPDATED, CREATED, TITLE, TYPE, COLOR }

/** The 12 Keep swatches, in the order that also ranks the colour sort. */
val PALETTE: List<Pair<String, String?>> = listOf(
    "Default" to null,
    "Red" to "#F28B82",
    "Orange" to "#FBBC04",
    "Yellow" to "#FFF475",
    "Green" to "#CCFF90",
    "Teal" to "#A7FFEB",
    "Cerulean" to "#CBF0F8",
    "Blue" to "#AECBFA",
    "Purple" to "#D7AEFB",
    "Pink" to "#FDCFE8",
    "Brown" to "#E6C9A8",
    "Gray" to "#E8EAED",
)

data class UiState(
    val notes: List<Note> = emptyList(),
    val folders: List<String> = emptyList(),
    val tags: Map<String, Int> = emptyMap(),
    val filter: Filter = Filter.Home,
    val query: String = "",
    val sortField: SortField = SortField.UPDATED,
    val sortAscending: Boolean = false,
    val selected: Set<String> = emptySet(),
    val openNoteId: String? = null,
    val server: ServerConfig = ServerConfig("", "", ""),
    val syncing: Boolean = false,
    val syncMessage: String? = null,
) {
    val selecting get() = selected.isNotEmpty()
    val openNote get() = notes.firstOrNull { it.id == openNoteId }
}

class NotesViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("notes", 0)
    private val store = Store(File(app.filesDir, "vault"), Store.deviceId(app.filesDir))

    private val _state = MutableStateFlow(
        UiState(
            sortField = runCatching { SortField.valueOf(prefs.getString("sortField", "")!!) }
                .getOrDefault(SortField.UPDATED),
            sortAscending = prefs.getBoolean("sortAsc", false),
            server = ServerConfig(
                prefs.getString("serverUrl", "")!!,
                prefs.getString("serverUser", "")!!,
                prefs.getString("serverPass", "")!!,
            ),
        )
    )
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.sweepTrash(prefs.getInt("retentionDays", 0)) }
            reload()
            // Sync on open: the desktop is the server, so whatever it has been
            // doing since the phone was last online lands before the first tap.
            if (_state.value.server.configured) syncNow()
        }
    }

    private suspend fun reload() {
        val notes = withContext(Dispatchers.IO) { store.loadAll() }
        val folders = withContext(Dispatchers.IO) { store.folders() }
        _state.value = _state.value.copy(notes = notes, folders = folders, tags = store.tagCounts(notes))
    }

    private fun write(block: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) { block() }
        reload()
    }

    // --- navigation --------------------------------------------------------

    fun setFilter(f: Filter) = _state.update { it.copy(filter = f, selected = emptySet(), query = "") }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun open(id: String?) = _state.update { it.copy(openNoteId = id, selected = emptySet()) }
    fun setSort(field: SortField, ascending: Boolean) {
        prefs.edit().putString("sortField", field.name).putBoolean("sortAsc", ascending).apply()
        _state.update { it.copy(sortField = field, sortAscending = ascending) }
    }

    fun toggleSelected(id: String) = _state.update {
        it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id)
    }

    fun selectAll() = _state.update { it.copy(selected = visibleNotes(it).map { n -> n.id }.toSet()) }
    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    // --- single-note edits -------------------------------------------------

    fun create(type: NoteType) {
        val filter = _state.value.filter
        val note = Note(
            deviceId = store.deviceId,
            noteType = type,
            checklistItems = if (type == NoteType.CHECKLIST) emptyList() else null,
            folderName = (filter as? Filter.Folder)?.name,
            labels = (filter as? Filter.Tag)?.let { listOf(it.name) },
            isPinned = filter == Filter.Pinned,
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(note) }
            reload()
            open(note.id)
        }
    }

    /** Autosave path: every edit stamps `updatedAt` — the last-write-wins key. */
    fun update(note: Note) {
        val stamped = note.copy(updatedAt = System.currentTimeMillis())
        _state.update { s -> s.copy(notes = s.notes.map { if (it.id == stamped.id) stamped else it }) }
        write { store.save(stamped) }
    }

    fun togglePin(note: Note) = update(note.copy(isPinned = !note.isPinned))
    fun setArchived(note: Note, archived: Boolean) =
        update(note.copy(archivedAt = if (archived) System.currentTimeMillis() else null))

    fun trash(note: Note) = update(note.copy(trashedAt = System.currentTimeMillis()))
    fun restore(note: Note) = update(note.copy(trashedAt = null))
    fun deleteForever(note: Note) = write { store.delete(note) }
    fun emptyTrash() = write { store.emptyTrash() }

    fun setColor(note: Note, hex: String?) = update(note.copy(color = hex))

    fun addTag(note: Note, tag: String) {
        val t = tag.trim()
        if (t.isEmpty() || note.labels.orEmpty().contains(t)) return
        update(note.copy(labels = note.labels.orEmpty() + t))
    }

    fun removeTag(note: Note, tag: String) =
        update(note.copy(labels = (note.labels.orEmpty() - tag).ifEmpty { null }))

    // --- sync --------------------------------------------------------------

    fun saveServer(config: ServerConfig) {
        prefs.edit()
            .putString("serverUrl", config.url)
            .putString("serverUser", config.user)
            .putString("serverPass", config.password)
            .apply()
        _state.update { it.copy(server = config) }
    }

    fun syncNow() {
        val config = _state.value.server
        if (!config.configured || _state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, syncMessage = null) }
            val result = withContext(Dispatchers.IO) { WebDavSync(store, config).run() }
            reload()
            _state.update { it.copy(syncing = false, syncMessage = result.summary()) }
        }
    }

    fun testServer(config: ServerConfig) {
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, syncMessage = null) }
            val error = withContext(Dispatchers.IO) { WebDavSync(store, config).test() }
            _state.update { it.copy(syncing = false, syncMessage = error ?: "Connected") }
        }
    }

    fun clearSyncMessage() = _state.update { it.copy(syncMessage = null) }

    // --- folders / tags ----------------------------------------------------

    fun createFolder(name: String) = write { store.createFolder(name.trim()) }
    fun deleteFolder(name: String) = write { store.deleteFolder(name) }
    fun deleteTag(tag: String) = write { store.deleteTag(tag) }

    // --- bulk --------------------------------------------------------------

    private fun selectedNotes(s: UiState = _state.value) = s.notes.filter { it.id in s.selected }

    fun bulkArchive(archived: Boolean) = bulk { it.copy(archivedAt = if (archived) System.currentTimeMillis() else null) }
    fun bulkTrash() = bulk { it.copy(trashedAt = System.currentTimeMillis()) }
    fun bulkColor(hex: String?) = bulk { it.copy(color = hex) }

    /** Toggle semantics: a mixed selection pins everything; a uniformly pinned one unpins. */
    fun bulkPin() {
        val pinAll = !selectedNotes().all { it.isPinned }
        bulk { it.copy(isPinned = pinAll) }
    }

    fun bulkMove(folder: String?) {
        val notes = selectedNotes()
        clearSelection()
        write { notes.forEach { store.moveNote(it, folder) } }
    }

    private fun bulk(edit: (Note) -> Note) {
        val notes = selectedNotes()
        clearSelection()
        write { notes.forEach { store.save(edit(it).copy(updatedAt = System.currentTimeMillis())) } }
    }

    fun visibleNotes(s: UiState = _state.value): List<Note> = visible(s)

    private inline fun MutableStateFlow<UiState>.update(f: (UiState) -> UiState) {
        value = f(value)
    }
}

/**
 * Filter, search and sort (MAP.md §2). Pure so the rules can be reasoned about
 * in one place: Home shows loose notes only, archived is not trash, and a
 * search typed at Home goes global because scoped results next to a folder
 * rail are a lie.
 */
fun visible(s: UiState): List<Note> {
    val searching = s.query.isNotBlank()
    val pool = when {
        searching && s.filter == Filter.Home -> s.notes
        else -> when (val f = s.filter) {
            Filter.Home -> s.notes.filter { !it.isTrashed && !it.isArchived && it.folderName == null }
            Filter.Pinned -> s.notes.filter { !it.isTrashed && !it.isArchived && it.isPinned }
            Filter.Archived -> s.notes.filter { !it.isTrashed && it.isArchived }
            Filter.Trash -> s.notes.filter { it.isTrashed }
            is Filter.Folder -> s.notes.filter { !it.isTrashed && !it.isArchived && it.folderName == f.name }
            is Filter.Tag -> s.notes.filter { !it.isTrashed && it.labels.orEmpty().contains(f.name) }
        }
    }
    val hits = pool.filter { it.matches(s.query) }

    // Trash is recency-only: no pin float, and the sort setting does not apply.
    if (s.filter == Filter.Trash && !searching) {
        return hits.sortedByDescending { it.trashedAt ?: it.updatedAt }
    }
    return hits.sortedWith(
        compareByDescending<Note> { it.isPinned }
            .then(noteOrder(s.sortField, s.sortAscending))
            // Fixed tie-breakers, so the direction toggle flips only the primary key.
            .thenByDescending { it.updatedAt }
            .thenBy { it.id }
    )
}

private fun noteOrder(field: SortField, ascending: Boolean): Comparator<Note> {
    val asc: Comparator<Note> = when (field) {
        SortField.UPDATED -> compareBy { it.updatedAt }
        SortField.CREATED -> compareBy { it.createdAt }
        SortField.TITLE -> compareBy { it.title.lowercase() }
        SortField.TYPE -> compareBy { it.noteType.ordinal }
        SortField.COLOR -> compareBy { colorRank(it.color) }
    }
    return if (ascending) asc else asc.reversed()
}

/** Uncoloured first, then palette order — matching the desktop's colour sort. */
fun colorRank(hex: String?): Int {
    if (hex == null) return 0
    val i = PALETTE.indexOfFirst { it.second?.equals(hex, ignoreCase = true) == true }
    return if (i < 0) PALETTE.size else i
}
