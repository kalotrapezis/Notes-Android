package dev.local.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.toColorInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.local.notes.Filter
import dev.local.notes.NotesViewModel
import dev.local.notes.PALETTE
import dev.local.notes.SortField
import dev.local.notes.UiState
import dev.local.notes.data.Note
import dev.local.notes.data.NoteType
import dev.local.notes.data.glyphFor
import dev.local.notes.data.isLightColor
import dev.local.notes.data.relativeTime
import dev.local.notes.visible
import kotlinx.coroutines.launch

@Composable
fun NotesScreen(vm: NotesViewModel, state: UiState) {
    val open = state.openNote
    if (open != null) {
        EditorScreen(vm, open, state.folders)
        return
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var newFolder by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    // Sync says what happened where the user is looking, not only inside the
    // settings dialog they have already closed.
    LaunchedEffect(state.syncMessage) {
        val message = state.syncMessage
        if (message != null && !settings) {
            snackbar.showSnackbar(message)
            vm.clearSyncMessage()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                SidebarList(state, expanded = true, onPick = {
                    vm.setFilter(it)
                    scope.launch { drawer.close() }
                }, onDeleteFolder = vm::deleteFolder, onDeleteTag = vm::deleteTag,
                    onSettings = { settings = true; scope.launch { drawer.close() } },
                    onNewFolder = { newFolder = true; scope.launch { drawer.close() } })
            }
        },
    ) {
        Scaffold(
            floatingActionButton = { if (!state.selecting) NewNoteFab(vm) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { pad ->
            Row(Modifier.padding(pad).statusBarsPadding().fillMaxSize()) {
                // The rail is a lie next to global search results, and it is in
                // the way during multi-select — hidden in both (MAP.md §8).
                if (!state.selecting && state.query.isBlank()) {
                    Rail(
                        state,
                        onPick = vm::setFilter,
                        onMenu = { scope.launch { drawer.open() } },
                        onNewFolder = { newFolder = true },
                    )
                }
                Column(Modifier.fillMaxSize()) {
                    if (state.selecting) BulkBar(vm, state) else {
                        SearchPill(state.query, vm::setQuery)
                        SortRow(
                            state,
                            vm::setSort,
                            onNewFolder = { newFolder = true },
                            onEmptyTrash = { confirmEmpty = true },
                            onSync = vm::syncNow,
                        )
                    }
                    RefreshableGrid(vm, state)
                }
            }
        }
    }

    if (settings) ServerDialog(
        initial = state.server,
        busy = state.syncing,
        message = state.syncMessage,
        onDismiss = { settings = false; vm.clearSyncMessage() },
        onTest = vm::testServer,
        onSave = { vm.saveServer(it); vm.syncNow() },
    )

    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text("Empty trash?") },
        text = { Text("Every note in the trash is deleted permanently, on this device and the desktop.") },
        confirmButton = {
            TextButton({ vm.emptyTrash(); confirmEmpty = false }) { Text("Delete permanently") }
        },
        dismissButton = { TextButton({ confirmEmpty = false }) { Text("Cancel") } },
    )

    if (newFolder) TextPrompt("New folder", "Name", onDismiss = { newFolder = false }) {
        vm.createFolder(it)
        newFolder = false
    }
}

@Composable
private fun NewNoteFab(vm: NotesViewModel) {
    var menu by remember { mutableStateOf(false) }
    Box {
        ExtendedFloatingActionButton(
            onClick = { menu = true },
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("New") },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Note") }, onClick = { menu = false; vm.create(NoteType.TEXT) })
            DropdownMenuItem(text = { Text("Checklist") }, onClick = { menu = false; vm.create(NoteType.CHECKLIST) })
        }
    }
}

// --- sidebar ---------------------------------------------------------------

/** The four fixed views. Drawn icons, not emoji — emoji render at the mercy of
 *  the system font and looked nothing like a set. */
private val FIXED = listOf(
    Triple("Home", Filter.Home, Icons.Outlined.Home),
    Triple("Pinned", Filter.Pinned, Icons.Outlined.PushPin),
    Triple("Archived", Filter.Archived, Icons.Outlined.Inventory2),
    Triple("Trash", Filter.Trash, Icons.Outlined.DeleteOutline),
)

@Composable
private fun Rail(
    state: UiState,
    onPick: (Filter) -> Unit,
    onMenu: () -> Unit,
    onNewFolder: () -> Unit,
) {
    Column(
        Modifier
            .width(56.dp)
            .fillMaxSize()
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Open drawer") }
        IconButton(onClick = onNewFolder) { Icon(Icons.Default.CreateNewFolder, "New folder") }
        FIXED.forEach { (name, filter, icon) ->
            RailBadge(name, state.filter == filter, icon = icon) { onPick(filter) }
        }
        if (state.folders.isNotEmpty()) RailDivider()
        state.folders.forEach { f ->
            RailBadge(f, state.filter == Filter.Folder(f), glyph = glyphFor(f),
                corner = Icons.Default.Folder) { onPick(Filter.Folder(f)) }
        }
        if (state.tags.isNotEmpty()) RailDivider()
        state.tags.keys.forEach { t ->
            RailBadge(t, state.filter == Filter.Tag(t), glyph = glyphFor(t),
                corner = Icons.Default.Sell) { onPick(Filter.Tag(t)) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RailDivider() = HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 6.dp))

/**
 * One rail badge: a fixed view's icon, or a folder/tag's glyph with a small
 * corner mark saying which of the two it is — a collapsed rail is otherwise a
 * column of anonymous letters.
 */
@Composable
private fun RailBadge(
    name: String,
    selected: Boolean,
    glyph: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    corner: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    Box(Modifier.padding(vertical = 4.dp)) {
        Box(
            Modifier
                .size(40.dp)
                .background(if (selected) colors.secondaryContainer else Color.Transparent, CircleShape)
                .border(if (selected) 0.dp else 1.dp, colors.outlineVariant, CircleShape)
                .clickable(onClickLabel = name, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) Icon(icon, name, Modifier.size(20.dp)) else Text(glyph ?: "•")
        }
        if (corner != null) {
            Icon(
                corner,
                null,
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .background(colors.surfaceContainerLow, CircleShape),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SidebarList(
    state: UiState,
    expanded: Boolean,
    onPick: (Filter) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onDeleteTag: (String) -> Unit,
    onSettings: () -> Unit,
    onNewFolder: () -> Unit,
) {
    LazyColumn(Modifier.padding(8.dp)) {
        item {
            NavigationDrawerItem(
                icon = { Icon(Icons.Default.CreateNewFolder, null) },
                label = { Text("New folder…") },
                selected = false,
                onClick = onNewFolder,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        items(FIXED) { (name, filter, icon) ->
            NavigationDrawerItem(
                icon = { Icon(icon, null) },
                label = { Text(name) },
                selected = state.filter == filter,
                onClick = { onPick(filter) },
            )
        }
        if (state.folders.isNotEmpty()) item { SectionLabel("Folders") }
        items(state.folders) { f ->
            DrawerRow(glyphFor(f), f, null, state.filter == Filter.Folder(f), Icons.Default.Folder,
                onClick = { onPick(Filter.Folder(f)) }, onDelete = { onDeleteFolder(f) })
        }
        if (state.tags.isNotEmpty()) item { SectionLabel("Tags") }
        items(state.tags.entries.toList()) { (t, count) ->
            DrawerRow(glyphFor(t), t, count, state.filter == Filter.Tag(t), Icons.Default.Sell,
                onClick = { onPick(Filter.Tag(t)) }, onDelete = { onDeleteTag(t) })
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            NavigationDrawerItem(
                icon = { Icon(Icons.Default.Settings, null) },
                label = { Text("Server & sync") },
                selected = false,
                onClick = onSettings,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
    )

@Composable
private fun DrawerRow(
    glyph: String,
    name: String,
    count: Int?,
    selected: Boolean,
    kind: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        NavigationDrawerItem(
            icon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(kind, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(glyph)
                }
            },
            label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            badge = { Row { count?.let { Text("$it") }; IconButton({ menu = true }) { Text("⋮") } } },
            selected = selected,
            onClick = onClick,
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
        }
    }
}

// --- list header -----------------------------------------------------------

@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text("Search notes") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Default.Close, "Clear") }
        },
        singleLine = true,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun SortRow(
    state: UiState,
    onSort: (SortField, Boolean) -> Unit,
    onNewFolder: () -> Unit,
    onEmptyTrash: () -> Unit,
    onSync: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton({ menu = true }) {
                Icon(Icons.Default.Sort, null)
                Spacer(Modifier.width(4.dp))
                Text("${state.sortField.label()} ${if (state.sortAscending) "↑" else "↓"}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SortField.entries.forEach { f ->
                    DropdownMenuItem(
                        text = { Text(f.label()) },
                        trailingIcon = { if (f == state.sortField) Icon(Icons.Default.Check, null) },
                        onClick = { menu = false; onSort(f, state.sortAscending) },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(if (state.sortAscending) "Descending" else "Ascending") },
                    onClick = { menu = false; onSort(state.sortField, !state.sortAscending) },
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (state.server.configured) {
            IconButton(onSync, enabled = !state.syncing) { Icon(Icons.Default.Sync, "Sync now") }
        }
        if (state.filter == Filter.Trash) {
            TextButton(onEmptyTrash) { Text("Empty trash") }
        } else {
            IconButton(onNewFolder) { Icon(Icons.Default.CreateNewFolder, "New folder") }
        }
    }
}

private fun SortField.label() = name.lowercase().replaceFirstChar { it.uppercase() }

// --- the grid --------------------------------------------------------------

/** Pull down to sync — the gesture everyone tries first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshableGrid(vm: NotesViewModel, state: UiState) {
    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = vm::syncNow,
        indicator = {
            if (state.syncing) {
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
                    Surface(shape = CircleShape, tonalElevation = 6.dp, shadowElevation = 4.dp) {
                        WritingNote(
                            color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
    ) {
        NoteGrid(vm, state)
    }
}

@Composable
private fun NoteGrid(vm: NotesViewModel, state: UiState) {
    val notes = visible(state)
    if (notes.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (state.query.isBlank()) "Nothing here yet" else "No matches")
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(180.dp),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(notes, key = { it.id }) { note ->
            NoteCard(
                note = note,
                inTrash = note.isTrashed,
                selected = note.id in state.selected,
                onClick = { if (state.selecting) vm.toggleSelected(note.id) else vm.open(note.id) },
                onLongClick = { vm.toggleSelected(note.id) },
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(
    note: Note,
    inTrash: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val tint = note.color?.let { runCatching { Color(it.toColorInt()) }.getOrNull() }
    val onTint = if (tint != null && !isLightColor(note.color!!)) Color.White else Color.Black
    Card(
        colors = CardDefaults.cardColors(containerColor = tint ?: scheme.surfaceContainer),
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, scheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    note.title.ifBlank { "Untitled" },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (tint != null) onTint else Color.Unspecified,
                    modifier = Modifier.weight(1f),
                )
                when {
                    inTrash -> Icon(Icons.Default.Delete, null, Modifier.size(16.dp))
                    note.isPinned -> Icon(Icons.Default.PushPin, null, Modifier.size(16.dp))
                    note.noteType == NoteType.CHECKLIST -> Icon(Icons.Default.CheckBox, null, Modifier.size(16.dp))
                }
            }
            val preview = note.preview()
            if (preview.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    preview,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = if (tint != null) onTint else Color.Unspecified,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                relativeTime(note.updatedAt),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = if (tint != null) onTint else scheme.onSurfaceVariant,
            )
        }
    }
}

// --- multi-select ----------------------------------------------------------

@Composable
private fun BulkBar(vm: NotesViewModel, state: UiState) {
    var colors by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    val inArchive = state.filter == Filter.Archived
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.clearSelection() }) { Icon(Icons.Default.Close, "Cancel") }
            Text("${state.selected.size} selected", Modifier.weight(1f))
            IconButton({ vm.selectAll() }) { Icon(Icons.Default.SelectAll, "Select all") }
            IconButton({ vm.bulkPin() }) { Icon(Icons.Default.PushPin, "Pin") }
            Box {
                IconButton({ colors = true }) { Icon(Icons.Default.Palette, "Colour") }
                DropdownMenu(expanded = colors, onDismissRequest = { colors = false }) {
                    PALETTE.forEach { (name, hex) ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = { colors = false; vm.bulkColor(hex) },
                        )
                    }
                }
            }
            Box {
                IconButton({ move = true }) { Icon(Icons.Default.DriveFileMove, "Move") }
                DropdownMenu(expanded = move, onDismissRequest = { move = false }) {
                    DropdownMenuItem(text = { Text("Home (no folder)") }, onClick = { move = false; vm.bulkMove(null) })
                    state.folders.forEach { f ->
                        DropdownMenuItem(text = { Text(f) }, onClick = { move = false; vm.bulkMove(f) })
                    }
                }
            }
            IconButton({ vm.bulkArchive(!inArchive) }) {
                Icon(
                    if (inArchive) Icons.Default.Unarchive else Icons.Default.Archive,
                    if (inArchive) "Unarchive" else "Archive",
                )
            }
            IconButton({ vm.bulkTrash() }) { Icon(Icons.Default.Delete, "Trash") }
        }
    }
}

// --- shared bits -----------------------------------------------------------

@Composable
fun TextPrompt(title: String, label: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton({ if (text.isNotBlank()) onConfirm(text) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}


/** Server & sync settings — the desktop app's Settings → Server details. */
@Composable
private fun ServerDialog(
    initial: dev.local.notes.data.ServerConfig,
    busy: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onTest: (dev.local.notes.data.ServerConfig) -> Unit,
    onSave: (dev.local.notes.data.ServerConfig) -> Unit,
) {
    var url by remember { mutableStateOf(initial.url) }
    var user by remember { mutableStateOf(initial.user) }
    var pass by remember { mutableStateOf(initial.password) }
    val config = dev.local.notes.data.ServerConfig(url.trim(), user.trim(), pass)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server & sync") },
        text = {
            Column {
                Text(
                    "The desktop app is the server: copy the address, user and " +
                        "password from its Settings → Server.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(url, { url = it }, label = { Text("Address") },
                    placeholder = { Text("http://192.168.1.20:8080") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("User") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true)
                if (busy || message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(if (busy) "Working…" else message!!)
                }
            }
        },
        confirmButton = { TextButton({ onSave(config); onDismiss() }) { Text("Save & sync") } },
        dismissButton = {
            Row {
                TextButton({ onTest(config) }, enabled = !busy) { Text("Test") }
                TextButton(onDismiss) { Text("Close") }
            }
        },
    )
}
