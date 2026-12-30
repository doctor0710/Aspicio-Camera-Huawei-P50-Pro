package com.fearmikey.camera.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fearmikey.camera.SettingsGroup
import com.fearmikey.camera.SettingsItem
import com.fearmikey.camera.domain.model.MediaKind
import com.fearmikey.camera.domain.model.SaveFolder
import com.fearmikey.camera.domain.model.SaveFolders
import com.fearmikey.camera.domain.model.SaveParent
import com.fearmikey.camera.ui.theme.CameraAppTheme

/** The Save folder row's text: the default folder and how many types go elsewhere. */
fun saveFoldersSummary(folders: SaveFolders): String = folders.main.relativePath + when (val own = folders.own.size) {
    0 -> ""
    1 -> " · 1 type in its own folder"
    else -> " · $own types in their own folders"
}

/** The page open in [SaveFolderScreen] for the default folder; a type's page is its [MediaKind] name. */
private const val DEFAULT_PAGE = "default"

/**
 * The default folder, then each type of photo and video, which goes there too unless it gets a
 * folder of its own. A row opens the page with its choices ([FolderPage]).
 */
@Composable
fun SaveFolderScreen(
    folders: SaveFolders,
    onDefault: (SaveFolder) -> Unit,
    onKind: (MediaKind, SaveFolder?) -> Unit,
    onBack: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val listScroll = rememberScrollState()
    val close = { page = null }
    BackHandler(enabled = page != null, onBack = close)

    val kind = MediaKind.withOwnFolder.firstOrNull { it.name == page }
    when {
        page == DEFAULT_PAGE -> FolderPage(
            title = "Default folder",
            note = "For photos, and for every type that has no folder of its own.",
            folders = folders, current = folders.main, offerDefault = false,
            onSelect = { folder -> folder?.let(onDefault); close() }, onBack = close,
        )
        kind != null -> FolderPage(
            title = "${kind.label} folder", note = kindNote(kind),
            folders = folders, current = folders.own[kind], offerDefault = true,
            onSelect = { onKind(kind, it); close() }, onBack = close,
        )
        else -> SettingsPage("Save folder", onBack, listScroll) {
            SettingsGroup("Photos and everything else") {
                SettingsItem(Icons.Outlined.Folder, "Default folder", folders.main.relativePath, onClick = { page = DEFAULT_PAGE })
            }
            SettingsGroup("Use a different folder for") {
                MediaKind.withOwnFolder.forEach { entry ->
                    SettingsItem(kindIcon(entry), entry.label, folders.own[entry]?.relativePath ?: "Default folder", onClick = { page = entry.name })
                }
            }
            PageNote("Changes apply to new photos and videos. The ones you already have are not moved. Astro always saves to DCIM/Astro.")
        }
    }
}

/**
 * The folders to pick from: a tap on one chooses it and goes back. "New folder" opens
 * [NewFolderPage]. [current] is null while a type follows the default folder ([offerDefault] offers that).
 */
@Composable
private fun FolderPage(
    title: String,
    note: String,
    folders: SaveFolders,
    current: SaveFolder?,
    offerDefault: Boolean,
    onSelect: (SaveFolder?) -> Unit,
    onBack: () -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) {
        BackHandler { adding = false }
        NewFolderPage(onCreate = onSelect, onBack = { adding = false })
        return
    }
    SettingsPage(title, onBack, rememberScrollState()) {
        PageNote(note)
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            Column(Modifier.selectableGroup()) {
                if (offerDefault) {
                    FolderChoice("Default folder", "Now ${folders.main.relativePath}", selected = current == null) { onSelect(null) }
                }
                folders.choices.forEach { folder ->
                    FolderChoice(folder.relativePath, presetNote(folder), selected = current == folder) { onSelect(folder) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard { SettingsItem(Icons.Outlined.CreateNewFolder, "New folder", "Choose a name of your own", onClick = { adding = true }) }
    }
}

/** A page of its own, so that the keyboard hides nothing of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewFolderPage(onCreate: (SaveFolder) -> Unit, onBack: () -> Unit) {
    var parent by rememberSaveable { mutableStateOf(SaveParent.PICTURES) }
    var name by rememberSaveable { mutableStateOf("") }
    // An empty name is only an error once Save was tapped.
    var saveTapped by rememberSaveable { mutableStateOf(false) }
    val problem = SaveFolder.problem(name)?.takeIf { saveTapped || name.isNotEmpty() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = {
        saveTapped = true
        SaveFolder.of(parent, name)?.let(onCreate)
        Unit
    }

    SettingsPage("New folder", onBack, rememberScrollState()) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Folder name") },
            singleLine = true,
            isError = problem != null,
            supportingText = { Text(problem?.message ?: "Saves to ${parent.directory}/${name.trim().ifEmpty { "…" }}") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Inside", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                // Pictures first: it is the usual place for an app's own folder.
                SaveParent.entries.reversed().forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = parent == entry,
                        onClick = { parent = entry },
                        shape = SegmentedButtonDefaults.itemShape(index, SaveParent.entries.size),
                    ) { Text(entry.directory) }
                }
            }
        }
        Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Use this folder") }
    }
}

/** What the folder of [kind] is for, where the mode's name doesn't say it all. */
private fun kindNote(kind: MediaKind): String = when (kind) {
    MediaKind.NIGHT -> "For Night photos, also those Photo mode takes with Auto Night."
    MediaKind.PORTRAIT -> "For portraits, with the originals if you keep them."
    MediaKind.VIDEO -> "For videos. Photos taken while recording go to the default folder."
    else -> "For everything taken in ${kind.label}."
}

private fun presetNote(folder: SaveFolder): String? = when (folder) {
    SaveFolder.CAMERA -> "The usual folder for camera apps"
    SaveFolder.ASPICIO -> "Apart from other camera apps"
    else -> null
}

private fun kindIcon(kind: MediaKind): ImageVector = when (kind) {
    MediaKind.PHOTO -> Icons.Outlined.PhotoCamera
    MediaKind.PORTRAIT -> Icons.Outlined.Portrait
    MediaKind.NIGHT -> Icons.Outlined.NightsStay
    MediaKind.SLOW_MOTION -> Icons.Outlined.SlowMotionVideo
    MediaKind.TIME_LAPSE -> Icons.Outlined.Timelapse
    MediaKind.VIDEO -> Icons.Outlined.Videocam
    MediaKind.PANORAMA -> Icons.Outlined.Panorama
    MediaKind.LONG_EXPOSURE -> Icons.Outlined.ShutterSpeed
    MediaKind.SCAN -> Icons.Outlined.DocumentScanner
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    scroll: androidx.compose.foundation.ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val barColor = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = barColor,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            content = content,
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth(),
    ) { Column(Modifier.padding(vertical = 4.dp), content = content) }
}

@Composable
private fun FolderChoice(label: String, note: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PageNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
    )
}

@Preview(name = "Save folder", widthDp = 393, heightDp = 852)
@Composable
private fun SaveFolderScreenPreview() {
    CameraAppTheme {
        SaveFolderScreen(
            SaveFolders(own = mapOf(MediaKind.VIDEO to SaveFolder.ASPICIO)),
            onDefault = {}, onKind = { _, _ -> }, onBack = {},
        )
    }
}
