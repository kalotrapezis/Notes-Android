package dev.local.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.material.icons.filled.Description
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
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
    if (state.showSettings) {
        SettingsScreen(vm, state)
        return
    }
    val open = state.openNote

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var newFolder by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    // Sync says what happened where the user is looking, not only inside the
    // settings dialog they have already closed.
    LaunchedEffect(state.syncMessage) {
        val message = state.syncMessage
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.clearSyncMessage()
        }
    }

    // Wide enough for the sidebar AND a column of cards? Only then is pinning
    // offered — below that it would leave a sliver of notes beside it.
    BoxWithConstraints {
        val fits = maxWidth >= 720.dp
        val pinned = fits && state.settings.sidebarPinned
        // Split view once the list and the editor can both be useful side by
        // side — measured after the sidebar takes its share, or a pinned
        // sidebar would squeeze both panes into slivers.
        val split = maxWidth - (if (pinned) 300.dp else 0.dp) >= 700.dp
        val sidebar: @Composable () -> Unit = {
            SidebarList(
                state,
                pinned = pinned,
                canPin = fits,
                onTogglePin = { vm.updateSettings(state.settings.copy(sidebarPinned = !pinned)) },
                onPick = {
                    vm.setFilter(it)
                    if (!pinned) scope.launch { drawer.close() }
                },
                onDeleteFolder = vm::deleteFolder,
                onDeleteTag = vm::deleteTag,
                onSettings = {
                    vm.showSettings(true)
                    if (!pinned) scope.launch { drawer.close() }
                },
            )
        }

        if (!split && open != null) {
            // Narrow: the editor is the screen, as on a phone.
            EditorScreen(vm, open, state.folders, state.tags.keys.toList())
        } else if (pinned) {
            // Part of the layout now: no scrim, nothing floating over the notes.
            Row(Modifier.fillMaxSize()) {
                Surface(
                    Modifier.width(300.dp).fillMaxHeight(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.statusBarsPadding()) { sidebar() }
                }
                VerticalDivider()
                SplitContent(vm, state, snackbar, split, onMenu = null,
                    onNewFolder = { newFolder = true }, onEmptyTrash = { confirmEmpty = true })
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawer,
                drawerContent = { ModalDrawerSheet { sidebar() } },
            ) {
                SplitContent(vm, state, snackbar, split, onMenu = { scope.launch { drawer.open() } },
                    onNewFolder = { newFolder = true }, onEmptyTrash = { confirmEmpty = true })
            }
        }
    }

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

/**
 * The list, and beside it the editor when there is room. Without room the list
 * is the whole pane and opening a note swaps the screen (handled by the caller).
 */
@Composable
private fun SplitContent(
    vm: NotesViewModel,
    state: UiState,
    snackbar: SnackbarHostState,
    split: Boolean,
    onMenu: (() -> Unit)?,
    onNewFolder: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    if (!split) {
        NotesPane(vm, state, snackbar, onMenu, onNewFolder, onEmptyTrash, highlightId = null)
        return
    }
    val open = state.openNote
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NotesPane(vm, state, snackbar, onMenu, onNewFolder, onEmptyTrash, highlightId = open?.id)
        }
        VerticalDivider()
        Box(Modifier.weight(1.4f)) {
            if (open != null) {
                EditorScreen(vm, open, state.folders, state.tags.keys.toList())
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Pick a note, or start a new one",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Search, sort and the note grid — the same pane whether the sidebar is pinned. */
@Composable
private fun NotesPane(
    vm: NotesViewModel,
    state: UiState,
    snackbar: SnackbarHostState,
    onMenu: (() -> Unit)?,
    onNewFolder: () -> Unit,
    onEmptyTrash: () -> Unit,
    highlightId: String?,
) {
    Scaffold(
        topBar = { if (!state.selecting) AppHeader(onMenu) },
        floatingActionButton = { if (!state.selecting) NewNoteFab(vm, onNewFolder) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            // The rail is a lie next to global search results, and it is in the
            // way during multi-select — hidden in both (MAP.md §8). With the
            // sidebar pinned it would be the same list twice.
            if (onMenu != null && !state.selecting && state.query.isBlank()) {
                Rail(state, onPick = vm::setFilter)
            }
            Column(Modifier.fillMaxSize()) {
                if (state.selecting) BulkBar(vm, state) else {
                    SearchPill(state.query, vm::setQuery)
                    SortRow(state, vm::setSort, onEmptyTrash = onEmptyTrash)
                }
                RefreshableGrid(vm, state, highlightId)
            }
        }
    }
}

/**
 * The New button, opening into a small stack of pills above itself rather than
 * a dropdown — each action is its own target, sized for a thumb.
 *
 * The pills are translucent (a flat blur of what is behind them is not in the
 * toolkit without another dependency), kept high enough in alpha that the
 * labels stay legible over a coloured note card.
 */
@Composable
private fun NewNoteFab(vm: NotesViewModel, onNewFolder: () -> Unit) {
    var open by remember { mutableStateOf(false) }

    Column(horizontalAlignment = Alignment.End) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        ) {
            Column(horizontalAlignment = Alignment.End) {
                ActionPill(Icons.Default.Description, "Note") { open = false; vm.create(NoteType.TEXT) }
                ActionPill(Icons.Default.CheckBox, "Checklist") { open = false; vm.create(NoteType.CHECKLIST) }
                ActionPill(Icons.Default.CreateNewFolder, "New folder") { open = false; onNewFolder() }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { open = !open },
            icon = { Icon(if (open) Icons.Default.Close else Icons.Default.Add, null) },
            text = { Text("New") },
        )
    }
}

@Composable
private fun ActionPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = colors.surfaceContainerHigh.copy(alpha = 0.88f),
        contentColor = colors.onSurface,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(label)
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
private fun Rail(state: UiState, onPick: (Filter) -> Unit) {
    Column(
        Modifier
            .width(56.dp)
            .fillMaxSize()
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
    onPick: (Filter) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onDeleteTag: (String) -> Unit,
    onSettings: () -> Unit,
    pinned: Boolean = false,
    canPin: Boolean = false,
    onTogglePin: () -> Unit = {},
) {
    LazyColumn(Modifier.padding(8.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Notes",
                    Modifier.weight(1f),
                    style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                )
                if (canPin) {
                    IconButton(onTogglePin) {
                        Icon(
                            if (pinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                            if (pinned) "Unpin sidebar" else "Keep sidebar open",
                            tint = if (pinned) androidx.compose.material3.MaterialTheme.colorScheme.primary
                            else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(bottom = 8.dp))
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
            val count = state.notes.count { it.folderName == f && !it.isTrashed }
            DrawerRow(f, count, state.filter == Filter.Folder(f), Icons.Default.Folder,
                onClick = { onPick(Filter.Folder(f)) }, onDelete = { onDeleteFolder(f) })
        }
        if (state.tags.isNotEmpty()) item { SectionLabel("Tags") }
        items(state.tags.entries.toList()) { (t, count) ->
            DrawerRow(t, count, state.filter == Filter.Tag(t), Icons.Default.Sell,
                onClick = { onPick(Filter.Tag(t)) }, onDelete = { onDeleteTag(t) })
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            NavigationDrawerItem(
                icon = { Icon(Icons.Default.Settings, null) },
                label = { Text("Settings") },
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
            icon = { Icon(kind, null, Modifier.size(18.dp)) },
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
    onEmptyTrash: () -> Unit,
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
        if (state.filter == Filter.Trash) TextButton(onEmptyTrash) { Text("Empty trash") }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun SortField.label() = name.lowercase().replaceFirstChar { it.uppercase() }

/** The main screen title and build identity, owned by Scaffold like other screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppHeader(onMenu: (() -> Unit)?) {
    TopAppBar(
        navigationIcon = {
            if (onMenu != null) {
                IconButton(onMenu) { Icon(Icons.Default.Menu, "Open drawer") }
            }
        },
        title = {
            Text(
                "Notes",
                color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            )
        },
        actions = {
            Text(
                "v${dev.local.notes.BuildConfig.VERSION_NAME} (${dev.local.notes.BuildConfig.VERSION_CODE})",
                Modifier.padding(end = 16.dp),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

// --- the grid --------------------------------------------------------------

/** Pull down to sync — the gesture everyone tries first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshableGrid(vm: NotesViewModel, state: UiState, highlightId: String?) {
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
        NoteGrid(vm, state, highlightId)
    }
}

@Composable
private fun NoteGrid(vm: NotesViewModel, state: UiState, highlightId: String?) {
    val notes = visible(state)
    if (notes.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (state.query.isBlank()) "Nothing here yet" else "No matches")
        }
        return
    }
    // Home reads better in two blocks; every other view is already one subject,
    // and trash ignores pinning entirely.
    val sectioned = state.filter == Filter.Home && state.query.isBlank() &&
        notes.any { it.isPinned } && notes.any { !it.isPinned }
    val pinned = if (sectioned) notes.filter { it.isPinned } else emptyList()
    val rest = if (sectioned) notes.filterNot { it.isPinned } else notes

    LazyVerticalGrid(
        columns = GridCells.Adaptive(180.dp),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sectioned) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("Pinned") }
            items(pinned, key = { it.id }) { note ->
                NoteCard(
                    note = note,
                    inTrash = note.isTrashed,
                    selected = note.id in state.selected || note.id == highlightId,
                    onClick = { if (state.selecting) vm.toggleSelected(note.id) else vm.open(note.id) },
                    onLongClick = { vm.toggleSelected(note.id) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("Others") }
        }
        items(rest, key = { it.id }) { note ->
            NoteCard(
                note = note,
                inTrash = note.isTrashed,
                // In split view the open note is marked too — otherwise nothing
                // in the list says which one the editor is showing.
                selected = note.id in state.selected || note.id == highlightId,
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
                val iconTint = if (tint != null) onTint else scheme.onSurfaceVariant
                when {
                    inTrash -> Icon(Icons.Default.Delete, null, Modifier.size(16.dp), tint = iconTint)
                    note.isPinned -> Icon(Icons.Default.PushPin, null, Modifier.size(16.dp), tint = iconTint)
                    note.noteType == NoteType.CHECKLIST ->
                        Icon(Icons.Default.CheckBox, null, Modifier.size(16.dp), tint = iconTint)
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
            Text(
                "${state.selected.size}",
                Modifier.weight(1f),
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            )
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
