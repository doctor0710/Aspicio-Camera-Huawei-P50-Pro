package com.fearmikey.camera.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fearmikey.camera.domain.model.MediaKind
import com.fearmikey.camera.domain.model.SaveFolder
import com.fearmikey.camera.domain.model.SaveFolders
import com.fearmikey.camera.domain.model.SaveParent

/** The Save folder row's text: the main folder and how many kinds go elsewhere. */
fun saveFoldersSummary(folders: SaveFolders): String = folders.main.relativePath + when (val own = folders.own.size) {
    0 -> ""
    1 -> ", 1 type in its own folder"
    else -> ", $own types in their own folders"
}

/**
 * Settings > Save folder: the main folder, then each kind of photo and video, which goes there too
 * unless it gets a folder of its own. A tap opens [SaveFolderDialog]; each choice is saved at once.
 */
@Composable
fun SaveFoldersDialog(
    folders: SaveFolders,
    onMain: (SaveFolder) -> Unit,
    onKind: (MediaKind, SaveFolder?) -> Unit,
    onDismiss: () -> Unit,
) {
    var editMain by remember { mutableStateOf(false) }
    var editKind by remember { mutableStateOf<MediaKind?>(null) }
    if (editMain) {
        SaveFolderDialog("Main folder", folders.main, main = null, note = "For photos, and for everything that has no folder of its own.", onSelect = { if (it != null) onMain(it); editMain = false }, onDismiss = { editMain = false })
        return
    }
    editKind?.let { kind ->
        SaveFolderDialog(kind.label, folders.own[kind], main = folders.main, note = kindNote(kind), onSelect = { onKind(kind, it); editKind = null }, onDismiss = { editKind = null })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save folder") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                FolderRow("Main folder", folders.main.relativePath) { editMain = true }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                MediaKind.withOwnFolder.forEach { kind ->
                    FolderRow(kind.label, folders.own[kind]?.relativePath ?: "Same as main folder") { editKind = kind }
                }
                FolderNote("For new photos and videos. The ones you already have are not moved. Astro stays in DCIM/Astro.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** What the folder of [kind] is for, where the mode's name doesn't say it all. */
private fun kindNote(kind: MediaKind): String = when (kind) {
    MediaKind.NIGHT -> "For new Night photos, also those Photo mode takes with Auto Night."
    MediaKind.PORTRAIT -> "For new portraits, with the originals if you keep them."
    MediaKind.VIDEO -> "For new videos. Photos taken while recording go to the main folder."
    else -> "For new files. The ones you already have are not moved."
}

/**
 * One folder: DCIM/Camera, Pictures/Aspicio, or a typed name in DCIM or Pictures. For a kind of
 * photo or video [main] is the main folder and "Same as main folder" ([onSelect] with null) comes
 * first; [current] is null while that is chosen.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SaveFolderDialog(
    title: String,
    current: SaveFolder?,
    main: SaveFolder?,
    note: String,
    onSelect: (SaveFolder?) -> Unit,
    onDismiss: () -> Unit,
) {
    var sameAsMain by remember { mutableStateOf(current == null) }
    val custom = current?.takeIf { it.isCustom }
    /** The chosen preset; null = custom. */
    var preset by remember { mutableStateOf(current.takeIf { custom == null }) }
    var parent by remember { mutableStateOf(custom?.parent ?: SaveParent.PICTURES) }
    var name by remember { mutableStateOf(custom?.name ?: "") }
    // An empty name is only an error once Save was tapped.
    var saveTapped by remember { mutableStateOf(false) }
    val problem = SaveFolder.problem(name)?.takeIf { saveTapped || name.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Column(modifier = Modifier.selectableGroup()) {
                    if (main != null) {
                        FolderChoice("Same as main folder", selected = sameAsMain, note = main.relativePath) { sameAsMain = true }
                    }
                    SaveFolder.presets.forEach {
                        FolderChoice(it.relativePath, selected = !sameAsMain && preset == it) { preset = it; sameAsMain = false }
                    }
                    FolderChoice("Custom folder", selected = !sameAsMain && preset == null) { preset = null; sameAsMain = false }
                }
                if (!sameAsMain && preset == null) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        SaveParent.entries.forEachIndexed { index, entry ->
                            SegmentedButton(
                                selected = parent == entry,
                                onClick = { parent = entry },
                                shape = SegmentedButtonDefaults.itemShape(index, SaveParent.entries.size),
                            ) { Text(entry.directory) }
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Folder name") },
                        singleLine = true,
                        isError = problem != null,
                        supportingText = {
                            Text(problem?.message ?: "Saved to ${parent.directory}/${name.trim().ifEmpty { "…" }}")
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                FolderNote(note)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                saveTapped = true
                if (sameAsMain) onSelect(null) else (preset ?: SaveFolder.of(parent, name))?.let(onSelect)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderChoice(label: String, selected: Boolean, note: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) FolderPath(note)
        }
    }
}

/** A folder in the list; opens its choices. */
@Composable
private fun FolderRow(label: String, folder: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        FolderPath(folder)
    }
}

@Composable
private fun FolderPath(path: String) {
    Text(path, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FolderNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
}
