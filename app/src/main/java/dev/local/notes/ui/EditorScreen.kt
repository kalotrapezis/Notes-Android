package dev.local.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import dev.local.notes.NotesViewModel
import dev.local.notes.PALETTE
import dev.local.notes.data.ChecklistItem
import dev.local.notes.data.Note
import dev.local.notes.data.NoteType
import kotlinx.coroutines.delay

private val SORT_OPTIONS = listOf(
    "MANUAL" to "Manual",
    "UNCHECKED_FIRST" to "Unchecked first",
    "CHECKED_FIRST" to "Checked first",
    "ALPHABETICAL_ASC" to "A → Z",
    "ALPHABETICAL_DESC" to "Z → A",
    "CREATION_DATE" to "Oldest first",
    "CREATION_DATE_DESC" to "Newest first",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(vm: NotesViewModel, note: Note, folders: List<String>, allTags: List<String>) {
    var title by remember(note.id) { mutableStateOf(note.title) }
    var body by remember(note.id) { mutableStateOf(TextFieldValue(note.content)) }
    var saved by remember(note.id) { mutableStateOf(true) }
    var overflow by remember { mutableStateOf(false) }
    var colors by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var reading by remember(note.id) { mutableStateOf(false) }
    var hideMarkdown by remember(note.id) { mutableStateOf(false) }

    // Autosave. ponytail: a 500 ms debounce, not a diff engine — a note is a
    // few KB, so a whole-file write per pause is cheaper than tracking spans.
    LaunchedEffect(title, body.text) {
        if (title == note.title && body.text == note.content) return@LaunchedEffect
        saved = false
        delay(500)
        vm.update(note.copy(title = title, content = body.text))
        saved = true
    }

    BackHandler { vm.open(null) }

    Scaffold(
        topBar = {
            BoxWithConstraints {
                val archiveInTopBar = maxWidth >= 400.dp
                TopAppBar(
                    navigationIcon = {
                        IconButton({ vm.open(null) }) { Icon(Icons.Default.ArrowBack, "Back") }
                    },
                    title = { Text(if (saved) "Saved" else "…", style = MaterialTheme.typography.labelMedium) },
                    actions = {
                        if (note.isTrashed) {
                            IconButton({ vm.restore(note); vm.open(null) }) {
                                Icon(Icons.Default.Restore, "Restore")
                            }
                            IconButton({ vm.deleteForever(note); vm.open(null) }) {
                                Icon(Icons.Default.DeleteForever, "Delete permanently")
                            }
                        } else {
                            if (note.noteType != NoteType.CHECKLIST) {
                                IconButton({ reading = !reading }) {
                                    Icon(
                                        if (reading) Icons.Default.Edit else Icons.Default.Visibility,
                                        if (reading) "Edit" else "Read view",
                                        tint = if (reading) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (!reading) {
                                    IconButton({ hideMarkdown = !hideMarkdown }) {
                                        Icon(
                                            Icons.Default.Code,
                                            if (hideMarkdown) "Show Markdown syntax" else "Hide Markdown syntax",
                                            tint = if (hideMarkdown) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            IconButton({ vm.togglePin(note) }) {
                                Icon(
                                    Icons.Default.PushPin,
                                    if (note.isPinned) "Unpin" else "Pin",
                                    tint = if (note.isPinned) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (archiveInTopBar) {
                                IconButton({ vm.setArchived(note, !note.isArchived) }) {
                                    Icon(
                                        if (note.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                                        if (note.isArchived) "Unarchive" else "Archive",
                                    )
                                }
                            }
                            Box {
                                IconButton({ overflow = true }) { Icon(Icons.Default.MoreVert, "More") }
                                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Move to folder") },
                                        onClick = { overflow = false; moving = true },
                                    )
                                    if (!archiveInTopBar) {
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    if (note.isArchived) Icons.Default.Unarchive
                                                    else Icons.Default.Archive,
                                                    null,
                                                )
                                            },
                                            text = { Text(if (note.isArchived) "Unarchive" else "Archive") },
                                            onClick = {
                                                overflow = false
                                                vm.setArchived(note, !note.isArchived)
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Add tag") },
                                        onClick = { overflow = false; tagging = true },
                                    )
                                }
                            }
                            IconButton({ vm.trash(note); vm.open(null) }) {
                                Icon(Icons.Default.Delete, "Trash")
                            }
                        }
                    },
                )
            }
        },
    ) { pad ->
        // Title on top, then the note; tags and the format bar sit at the
        // bottom, right above the keyboard, where the thumb already is.
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
        ) {
            TextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Title") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                colors = transparentFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Box(Modifier.weight(1f)) {
                if (note.noteType == NoteType.CHECKLIST) {
                    ChecklistEditor(vm, note)
                } else if (reading) {
                    // Read view: the same text with the markers resolved. Tap to
                    // get back to editing, since that is what a tap means here.
                    Text(
                        renderMarkdown(body.text),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .clickable { reading = false }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else {
                    TextField(
                        value = body,
                        onValueChange = { body = it },
                        placeholder = { Text("Write in Markdown — # heading, **bold**, - list") },
                        visualTransformation = if (hideMarkdown) markdownVisualTransformation() else VisualTransformation.None,
                        colors = transparentFieldColors(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            TagRow(note, onRemove = { vm.removeTag(note, it) }, onAdd = { tagging = true })

            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
                // fillMaxWidth: in read view the format buttons are gone, and
                // without it the bar shrank to a stub around the colour dot.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    ColourDot(note.color) { colors = true }
                    if (note.noteType != NoteType.CHECKLIST && !reading) {
                        FormatToolbar { wrap, prefix -> body = applyFormat(body, wrap, prefix) }
                    }
                }
            }
        }
    }

    if (colors) ColourSheet(onDismiss = { colors = false }) { hex ->
        vm.setColor(note, hex); colors = false
    }
    if (moving) {
        DropdownMenu(expanded = true, onDismissRequest = { moving = false }) {
            DropdownMenuItem(text = { Text("Home (no folder)") }, onClick = {
                moving = false; vm.update(note.copy(folderName = null))
            })
            folders.forEach { f ->
                DropdownMenuItem(text = { Text(f) }, onClick = { moving = false; vm.update(note.copy(folderName = f)) })
            }
        }
    }
    if (tagging) TagPicker(
        existing = allTags.filterNot { it in note.labels.orEmpty() },
        onDismiss = { tagging = false },
    ) { vm.addTag(note, it); tagging = false }
}

/**
 * Pick a tag already in the vault, or type a new one. Retyping "Μεταπτυχιακό"
 * by hand is how a vault ends up with three spellings of the same tag.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPicker(existing: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var fresh by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add tag") },
        text = {
            Column {
                if (existing.isEmpty()) {
                    Text("No tags yet — type the first one.")
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        existing.forEach { tag ->
                            AssistChip(onClick = { onPick(tag) }, label = { Text(tag) })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = fresh,
                    onValueChange = { fresh = it },
                    label = { Text("New tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton({ if (fresh.isNotBlank()) onPick(fresh.trim()) }, enabled = fresh.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** The note's colour, as a tappable dot — the only place colour appears in the editor. */
@Composable
private fun ColourDot(hex: String?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fill = hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
    Box(
        Modifier
            .padding(start = 12.dp, top = 10.dp, end = 4.dp)
            .size(28.dp)
            .background(fill ?: Color.Transparent, CircleShape)
            .border(1.dp, if (fill == null) scheme.outline else scheme.outlineVariant, CircleShape)
            .clickable(onClickLabel = "Colour", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (fill == null) Icon(Icons.Default.Palette, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(note: Note, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        note.labels.orEmpty().forEach { tag ->
            AssistChip(
                onClick = { onRemove(tag) },
                label = { Text(tag) },
                trailingIcon = { Icon(Icons.Default.Close, "Remove $tag", Modifier.size(14.dp)) },
            )
        }
        AssistChip(onClick = onAdd, label = { Text("+ tag") })
    }
}

// --- checklist -------------------------------------------------------------

@Composable
private fun ChecklistEditor(vm: NotesViewModel, note: Note) {
    val items = note.checklistItems.orEmpty().sortedBy { it.order }
    val unchecked = items.filterNot { it.isChecked }
    val checked = items.filter { it.isChecked }
    var sortMenu by remember { mutableStateOf(false) }

    fun write(next: List<ChecklistItem>) =
        vm.update(note.copy(checklistItems = next.mapIndexed { i, item -> item.copy(order = i) }))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        unchecked.forEach { ItemRow(it, items, ::write) }

        if (checked.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                "${checked.size} completed",
                Modifier.padding(start = 16.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            checked.forEach { ItemRow(it, items, ::write) }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ write(items + ChecklistItem(order = items.size)) }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Add item")
            }
            Spacer(Modifier.weight(1f))
            Box {
                TextButton({ sortMenu = true }) { Icon(Icons.Default.Sort, null); Text(" Sort items") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SORT_OPTIONS.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            // A one-time re-sort: it rewrites order AND
                            // originalOrder, becoming the new manual baseline.
                            onClick = { sortMenu = false; vm.update(note.sortChecklist(key)) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun ItemRow(item: ChecklistItem, all: List<ChecklistItem>, write: (List<ChecklistItem>) -> Unit) {
    var text by remember(item.id) { mutableStateOf(item.text) }
    LaunchedEffect(text) {
        if (text == item.text) return@LaunchedEffect
        delay(500)
        write(all.map { if (it.id == item.id) it.copy(text = text) else it })
    }
    Row(verticalAlignment = Alignment.Top) {
        Checkbox(
            checked = item.isChecked,
            onCheckedChange = { on -> write(all.map { if (it.id == item.id) it.copy(isChecked = on) else it }) },
        )
        TextField(
            value = text,
            onValueChange = { text = it },
            // Multiline: one item, one checked state (MAP.md §3).
            colors = transparentFieldColors(),
            modifier = Modifier.weight(1f),
        )
        IconButton({ write(all.filterNot { it.id == item.id }) }) {
            Icon(Icons.Default.Close, "Delete item", Modifier.size(18.dp))
        }
    }
}

// --- formatting ------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatToolbar(onApply: (wrap: String?, linePrefix: String?) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
            "B" to { onApply("**", null) },
            "I" to { onApply("*", null) },
            "S" to { onApply("~~", null) },
            "`" to { onApply("`", null) },
            "H1" to { onApply(null, "# ") },
            "H2" to { onApply(null, "## ") },
            "H3" to { onApply(null, "### ") },
            "•" to { onApply(null, "- ") },
            "1." to { onApply(null, "1. ") },
            "[ ]" to { onApply(null, "- [ ] ") },
            "\"" to { onApply(null, "> ") },
        ).forEach { (label, action) ->
            TextButton(onClick = action) { Text(label) }
        }
    }
}

/**
 * Inserts markdown around the selection (or at the caret) — the toolbar writes
 * markdown, it does not carry its own formatting state. Markdown stays the
 * single source of truth in `content`.
 */
fun applyFormat(value: TextFieldValue, wrap: String?, linePrefix: String?): TextFieldValue {
    val text = value.text
    val sel = value.selection
    if (linePrefix != null) {
        val lineStart = text.lastIndexOf('\n', (sel.start - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        return TextFieldValue(
            text.substring(0, lineStart) + linePrefix + text.substring(lineStart),
            TextRange(sel.start + linePrefix.length),
        )
    }
    val w = wrap ?: return value
    val selected = text.substring(sel.start, sel.end)
    val new = text.substring(0, sel.start) + w + selected + w + text.substring(sel.end)
    return TextFieldValue(new, TextRange(sel.start + w.length + selected.length))
}

// --- shared ----------------------------------------------------------------

@Composable
private fun ColourSheet(onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        PALETTE.forEach { (name, hex) ->
            DropdownMenuItem(
                leadingIcon = {
                    Box(
                        Modifier
                            .size(18.dp)
                            .background(
                                hex?.let { runCatching { Color(it.toColorInt()) }.getOrNull() } ?: Color.Transparent,
                                androidx.compose.foundation.shape.CircleShape,
                            )
                    )
                },
                text = { Text(name) },
                onClick = { onPick(hex) },
            )
        }
    }
}

/** Tints the whole editor with the note's colour, when it has one. */
private fun Modifier.noteTint(hex: String?): Modifier {
    val c = hex?.let { runCatching { Color(it.toColorInt()) }.getOrNull() } ?: return this
    return this.then(Modifier.background(c))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun transparentFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)
