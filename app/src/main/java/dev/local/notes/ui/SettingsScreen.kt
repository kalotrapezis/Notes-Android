package dev.local.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.local.notes.DEFAULT_VIEWS
import dev.local.notes.NotesViewModel
import dev.local.notes.RETENTION_OPTIONS
import dev.local.notes.ServerProfile
import dev.local.notes.UiState
import dev.local.notes.data.ServerConfig
import dev.local.notes.data.relativeTime

/**
 * Settings, following the desktop app's pages (Server & sync · Storage · About).
 * What the desktop has and a phone cannot: a chosen notes directory, a bind
 * address, OS autostart, and the tags→folders conversion — that one is a
 * whole-library rewrite, and doing it on the machine with a backup button is
 * the safer half of the pair.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: NotesViewModel, state: UiState) {
    BackHandler { vm.showSettings(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton({ vm.showSettings(false) }) { Icon(Icons.Default.ArrowBack, "Back") }
                },
                title = { Text("Settings") },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            ServerSection(vm, state)
            SectionDivider()
            StorageSection(vm, state)
            SectionDivider()
            AboutSection(state)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ServerSection(vm: NotesViewModel, state: UiState) {
    var url by remember { mutableStateOf(state.server.url) }
    var user by remember { mutableStateOf(state.server.user) }
    var pass by remember { mutableStateOf(state.server.password) }
    val config = ServerConfig(url.trim(), user.trim(), pass)

    SectionTitle("Server & sync")
    Text(
        "The desktop app is the server. Copy the address, user and password from " +
            "its Settings → Server; the address needs the port too. Save one per " +
            "place below — if the current one cannot be reached, sync tries the others.",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))
    val clipboard = LocalClipboardManager.current
    OutlinedTextField(
        url, { url = it }, label = { Text("Address") },
        placeholder = { Text("192.168.1.14:8080") },
        singleLine = true,
        trailingIcon = { CopyButton(url, clipboard) },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        user, { user = it }, label = { Text("User") }, singleLine = true,
        trailingIcon = { CopyButton(user, clipboard) },
        modifier = Modifier.fillMaxWidth(),
    )
    var reveal by remember { mutableStateOf(false) }
    OutlinedTextField(
        pass, { pass = it }, label = { Text("Password") }, singleLine = true,
        // Masked by default: this gets opened wherever the phone happens to be.
        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            Row {
                IconButton({ reveal = !reveal }) {
                    Icon(if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (reveal) "Hide password" else "Show password")
                }
                CopyButton(pass, clipboard)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ vm.testServer(config) }, enabled = !state.syncing) { Text("Test") }
        TextButton({ vm.saveServer(config); vm.syncNow() }) { Text("Save & sync") }
        Spacer(Modifier.weight(1f))
        if (state.syncing) WritingNote(MaterialTheme.colorScheme.primary, size = 28.dp)
    }
    state.syncMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

    ProfilePills(
        profiles = state.profiles,
        current = config,
        onApply = { url = it.url; user = it.user; pass = it.password; vm.applyProfile(it) },
        onSave = { vm.saveProfile(it, config) },
        onDelete = vm::deleteProfile,
    )

    SwitchRow(
        "Sync when the app opens",
        "Otherwise sync only on pull-down or the sync button",
        state.settings.syncOnOpen,
    ) { vm.updateSettings(state.settings.copy(syncOnOpen = it)) }

    InfoRow(
        "Last sync",
        if (state.lastSync == 0L) "Never" else relativeTime(state.lastSync),
    )
}

@Composable
private fun StorageSection(vm: NotesViewModel, state: UiState) {
    SectionTitle("Storage")

    ChoiceRow(
        title = "Open on",
        subtitle = "Section shown when the app starts",
        options = DEFAULT_VIEWS,
        selected = state.settings.defaultView,
        label = { it },
    ) { vm.updateSettings(state.settings.copy(defaultView = it)) }

    ChoiceRow(
        title = "Empty trash",
        subtitle = "Permanently delete trashed notes after this long",
        options = RETENTION_OPTIONS,
        selected = RETENTION_OPTIONS.first { it.second == state.settings.retentionDays },
        label = { it.first },
    ) { vm.updateSettings(state.settings.copy(retentionDays = it.second)) }

    SwitchRow(
        "Markdown mirror",
        "Also write /notes-md/ for external editors",
        state.settings.markdownMirror,
    ) { vm.updateSettings(state.settings.copy(markdownMirror = it)) }

    InfoRow("Notes folder", state.vaultPath)
    InfoRow("On disk", formatBytes(state.vaultBytes))
    InfoRow(
        "Contents",
        "${state.notes.count { !it.isTrashed }} notes · ${state.folders.size} folders · " +
            "${state.tags.size} tags · ${state.notes.count { it.isTrashed }} in trash",
    )
}

@Composable
private fun AboutSection(state: UiState) {
    SectionTitle("About")
    InfoRow("Notes", "Version 0.0.1")
    Text(
        "A notes app for Android that shares one vault with the GTK4 desktop app " +
            "Notes, which is also the sync server. Notes are plain files: JSON " +
            "masters in notes/, a readable Markdown mirror in notes-md/.",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))
    InfoRow("Device id", state.deviceId)
    InfoRow("Licence", "AGPL-3.0")
    Spacer(Modifier.height(8.dp))
    Text(
        "Written from scratch, not a fork. The vault format — JSON field names, " +
            "the Markdown mirror, the deletion ledger — comes from " +
            "inventory69/simple-notes-sync (AGPL-3.0), reproduced so one vault " +
            "stays readable by either app.",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        "Import from Google Keep or an Obsidian vault, backups, and converting " +
            "tags to folders live in the desktop app — they run once, and the " +
            "result arrives here through sync.",
        style = MaterialTheme.typography.bodySmall,
    )
}

/**
 * One pill per place the phone syncs from — home, work, the cafe. Tap to
 * switch and sync; "+" saves whatever is in the fields above; long-press a
 * pill to forget it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProfilePills(
    profiles: List<ServerProfile>,
    current: ServerConfig,
    onApply: (ServerProfile) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (ServerProfile) -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ServerProfile?>(null) }

    Spacer(Modifier.height(8.dp))
    Text("Saved servers", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { profile ->
            FilterChip(
                selected = profile.url == current.url && profile.user == current.user,
                onClick = { onApply(profile) },
                label = { Text(profile.name) },
                modifier = Modifier.combinedClickable(
                    onClick = { onApply(profile) },
                    onLongClick = { pendingDelete = profile },
                ),
            )
        }
        AssistChip(onClick = { naming = true }, label = { Text("+") })
    }
    if (profiles.isEmpty()) {
        Text(
            "Save this address as \"Home\", \"Work\", and so on, then switch with one tap.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    if (naming) TextPrompt("Save server as", "Name", onDismiss = { naming = false }) { name ->
        naming = false
        if (name.isNotBlank()) onSave(name)
    }
    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Forget \"${profile.name}\"?") },
            text = { Text("Only the saved address is removed. Your notes are untouched.") },
            confirmButton = { TextButton({ onDelete(profile); pendingDelete = null }) { Text("Forget") } },
            dismissButton = { TextButton({ pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

/** Copies a field, so the pair can be moved between devices without retyping. */
@Composable
private fun CopyButton(value: String, clipboard: androidx.compose.ui.platform.ClipboardManager) {
    IconButton({ if (value.isNotEmpty()) clipboard.setText(AnnotatedString(value)) }) {
        Icon(Icons.Default.ContentCopy, "Copy", Modifier.size(18.dp))
    }
}

// --- small pieces ----------------------------------------------------------

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(16.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun SectionDivider() {
    Spacer(Modifier.height(16.dp))
    HorizontalDivider()
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.width(120.dp), style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            overflow = TextOverflow.Ellipsis,
            maxLines = 3,
        )
    }
}

/** A titled row that opens a menu of choices — the desktop's ComboRow. */
@Composable
private fun <T> ChoiceRow(
    title: String,
    subtitle: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Box {
            TextButton({ open = true }) { Text(label(selected)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        trailingIcon = { if (option == selected) Icon(Icons.Default.Check, null) },
                        onClick = { open = false; onPick(option) },
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} kB"
    else -> "$bytes bytes"
}
