package com.fearmikey.camera.ui.settings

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
import com.fearmikey.camera.domain.model.SaveFolder
import com.fearmikey.camera.domain.model.SaveParent

/** Settings > Save folder: DCIM/Camera, Pictures/Aspicio, or a typed name in DCIM or Pictures. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SaveFolderDialog(current: SaveFolder, onSelect: (SaveFolder) -> Unit, onDismiss: () -> Unit) {
    /** The chosen preset; null = custom. */
    var preset by remember { mutableStateOf(current.takeUnless { it.isCustom }) }
    var parent by remember { mutableStateOf(if (current.isCustom) current.parent else SaveParent.PICTURES) }
    var name by remember { mutableStateOf(if (current.isCustom) current.name else "") }
    // An empty name is only an error once Save was tapped.
    var saveTapped by remember { mutableStateOf(false) }
    val problem = SaveFolder.problem(name)?.takeIf { saveTapped || name.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save folder") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Column(modifier = Modifier.selectableGroup()) {
                    SaveFolder.presets.forEach { FolderChoice(it.relativePath, selected = preset == it) { preset = it } }
                    FolderChoice("Custom folder", selected = preset == null) { preset = null }
                }
                if (preset == null) {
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
                Text(
                    "For new photos and videos. The ones you already have are not moved. Astro stays in DCIM/Astro.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                saveTapped = true
                (preset ?: SaveFolder.of(parent, name))?.let(onSelect)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderChoice(label: String, selected: Boolean, onClick: () -> Unit) {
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
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
