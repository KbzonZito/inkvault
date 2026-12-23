package dev.martinvergara.pizarra.ui.home

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import dev.martinvergara.pizarra.ui.components.NameDialog
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.launch.ObsidianLinks
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.ui.gallery.GalleryViewModel

/** Pins and recents follow drawings that were renamed, moved or deleted (their uri changes). */
fun AppSettings.follow(pairs: List<Pair<DrawingRef, DrawingRef>>): AppSettings {
    val to = pairs.filter { it.first.uri != it.second.uri }.associate { it.first.uri to it.second.uri }
    if (pinned.none { it in to } && recent.none { it in to }) return this
    return copy(pinned = pinned.mapTo(LinkedHashSet()) { to[it] ?: it }, recent = recent.map { to[it] ?: it })
}

/** Everything a long press on a drawing offers, with its dialogs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingActions(
    target: DrawingRef?, moving: List<DrawingRef>, vm: GalleryViewModel, onClose: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSelect: (DrawingRef) -> Unit, onMove: (List<DrawingRef>) -> Unit, onShare: (List<DrawingRef>) -> Unit, onDelete: (List<DrawingRef>) -> Unit,
) {
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    var renaming by remember { mutableStateOf<DrawingRef?>(null) }

    target?.let { ref ->
        ModalBottomSheet(onDismissRequest = { onClose() }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Text(ref.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                SheetItem(stringResource(R.string.action_select_more)) { onSelect(ref); onClose() }
                val isPinned = ref.uri in settings.pinned
                SheetItem(stringResource(if (isPinned) R.string.action_unpin else R.string.action_pin)) {
                    onUpdateSettings { st -> st.copy(pinned = if (isPinned) st.pinned - ref.uri else st.pinned + ref.uri) }
                    onClose()
                }
                SheetItem(stringResource(R.string.menu_rename)) { renaming = ref; onClose() }
                SheetItem(stringResource(R.string.action_move)) { onMove(listOf(ref)); onClose() }
                SheetItem(stringResource(R.string.action_duplicate)) { vm.duplicate(ref); onClose() }
                SheetItem(stringResource(R.string.menu_export_png)) { onShare(listOf(ref)); onClose() }
                if (settings.vaultUri != null) {
                    SheetItem(stringResource(R.string.menu_copy_embed)) {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm.setPrimaryClip(ClipData.newPlainText("Obsidian", ObsidianLinks.embed(ref)))
                        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
                        onClose()
                    }
                    SheetItem(stringResource(R.string.menu_open_obsidian)) {
                        ObsidianLinks.openUri(settings.vaultUri, ref)?.let { uri ->
                            try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            catch (_: ActivityNotFoundException) { Toast.makeText(context, R.string.no_obsidian, Toast.LENGTH_SHORT).show() }
                        }
                        onClose()
                    }
                }
                SheetItem(stringResource(R.string.action_delete)) { onDelete(listOf(ref)); onClose() }
            }
        }
    }
    renaming?.let { ref ->
        NameDialog(stringResource(R.string.menu_rename), ref.name, onDismiss = { renaming = null }) { name ->
            vm.rename(ref, name) { pairs -> onUpdateSettings { it.follow(pairs) } }
        }
    }
    if (moving.isNotEmpty()) MoveSheet(moving, vm.folders, onDismiss = { onMove(emptyList()) }) { folder ->
        vm.move(moving, folder) { pairs -> onUpdateSettings { it.follow(pairs) } }
        onMove(emptyList())
        onClose()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveSheet(refs: List<DrawingRef>, folders: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var newFolder by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(refs.singleOrNull()?.let { stringResource(R.string.move_title, it.name) } ?: pluralStringResource(R.plurals.move_title_many, refs.size, refs.size), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(folders.filter { f -> refs.any { it.folder != f } }, key = { it }) { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onMove(f) }.padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column {
                            Text(folderLabel(f), style = MaterialTheme.typography.bodyLarge)
                            if (f.contains('/')) Text(f, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    newFolder, { newFolder = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.move_new_folder)) },
                    leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) },
                )
                IconButton(onClick = { onMove(newFolder.trim().trim('/')) }, enabled = newFolder.isNotBlank()) {
                    Icon(Icons.Outlined.Check, stringResource(R.string.move_here))
                }
            }
        }
    }
}

@Composable
private fun SheetItem(text: String, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp))
}
