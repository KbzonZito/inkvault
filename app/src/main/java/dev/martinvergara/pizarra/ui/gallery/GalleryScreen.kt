package dev.martinvergara.pizarra.ui.gallery

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.martinvergara.pizarra.R
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.martinvergara.pizarra.settings.GallerySort
import dev.martinvergara.pizarra.ui.sharedDrawing
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.CanvasTheme
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.ui.theme.isDark

/** Opens the system folder picker for the vault and keeps access across restarts. */
@Composable
fun rememberVaultPicker(onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val name = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)?.name
            onUpdateSettings { it.copy(vaultUri = uri.toString(), vaultName = name) }
        }
    }
    return { launcher.launch(null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    onOpen: (DrawingRef) -> Unit,
    onNewDrawing: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val vm: GalleryViewModel = viewModel()
    val context = androidx.compose.ui.platform.LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val settings = LocalAppSettings.current
    val hand = settings.hand
    vm.dark = when (settings.canvasTheme) {
        CanvasTheme.FollowApp -> settings.isDark()
        CanvasTheme.Light -> false
        CanvasTheme.Dark -> true
    }
    LaunchedEffect(settings.vaultUri, settings.drawingsFolder) { vm.bind(settings.vaultUri, settings.drawingsFolder) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var first = true
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (!first) vm.refresh(); first = false } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val pickVault = rememberVaultPicker(onUpdateSettings)
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Notices: a crash to report, unsaved drawings brought back, lost vault access, the support card
    var crash by remember { mutableStateOf(dev.martinvergara.pizarra.CrashLog.pending(context)) }
    var orphans by remember { mutableStateOf<List<dev.martinvergara.pizarra.storage.RecoveryJournal.Entry>>(emptyList()) }
    val journal = remember { dev.martinvergara.pizarra.storage.RecoveryJournal(context.applicationContext) }
    LaunchedEffect(vm.drawings) { orphans = journal.orphans() }
    val vaultLost = settings.vaultUri != null &&
        context.contentResolver.persistedUriPermissions.none { it.uri.toString() == settings.vaultUri && it.isWritePermission }
    val now = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) { if (settings.firstUse == 0L) onUpdateSettings { it.copy(firstUse = now) } }
    val showSupport = !settings.supportCardDone && settings.firstUse > 0 &&
        now - settings.firstUse > 30L * 24 * 60 * 60 * 1000 && settings.drawingsCreated >= 20
    LaunchedEffect(vm.drawings, settings.recent, settings.pinned) {
        if (!vm.loading) dev.martinvergara.pizarra.launch.Shortcuts.update(context, settings.recent, settings.pinned, vm.drawings)
    }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<DrawingRef?>(null) }
    var renaming by remember { mutableStateOf<DrawingRef?>(null) }
    var deleting by remember { mutableStateOf<DrawingRef?>(null) }
    var moving by remember { mutableStateOf<DrawingRef?>(null) }
    var folderFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }

    // Folders that hold drawings, for the filter chips
    val drawingFolders = vm.drawings.map { it.folder }.distinct().sortedBy { it.lowercase() }
    if (folderFilter != null && folderFilter !in drawingFolders && !vm.loading) folderFilter = null
    val filtered = vm.drawings.filter { ref ->
        (folderFilter == null || ref.folder == folderFilter) &&
            (query.isBlank() || ref.name.contains(query, true) || ref.folder.contains(query, true))
    }
    val sorted = when (settings.gallerySort) {
        GallerySort.Recent -> filtered.sortedByDescending { it.lastModified }
        GallerySort.Opened -> {
            // Opened most recently first; never-opened ones after them, newest first
            val order = settings.recent.withIndex().associate { (i, uri) -> uri to i }
            filtered.sortedWith(compareBy<DrawingRef> { order[it.uri] ?: Int.MAX_VALUE }.thenByDescending { it.lastModified })
        }
        GallerySort.Name -> filtered.sortedBy { it.name.lowercase() }
        GallerySort.Oldest -> filtered.sortedBy { it.lastModified }
    }
    val pinned = sorted.filter { it.uri in settings.pinned }
    val rest = sorted.filter { it.uri !in settings.pinned }
    /** Pins follow a drawing when it is renamed or moved (its uri changes). */
    val followPin: (DrawingRef, DrawingRef) -> Unit = { old, new ->
        if (old.uri != new.uri && (old.uri in settings.pinned || old.uri in settings.recent)) onUpdateSettings { st ->
            st.copy(
                pinned = if (old.uri in st.pinned) st.pinned - old.uri + new.uri else st.pinned,
                recent = st.recent.map { if (it == old.uri) new.uri else it },
            )
        }
    }
    val card = @Composable { ref: DrawingRef, mod: Modifier ->
        LaunchedEffect(ref.uri, ref.lastModified) { vm.requestThumbnail(ref) }
        DrawingCard(ref, vm.thumbnail(ref), ref.uri in settings.pinned, mod, onClick = { onOpen(ref) }, onLongClick = { actionsFor = ref })
    }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = vm.loading && vm.drawings.isNotEmpty(), onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 160.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.statusBarsPadding().padding(top = 32.dp, bottom = 12.dp, start = 4.dp)) {
                        Text(stringResource(R.string.gallery_title), style = MaterialTheme.typography.displayMedium)
                        Text(
                            settings.vaultName?.let { stringResource(R.string.gallery_vault, it) } ?: stringResource(R.string.gallery_subtitle),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!settings.onboarded) Onboarding(Modifier.padding(top = 16.dp), onHelp = onOpenHelp) { onUpdateSettings { it.copy(onboarded = true) } }
                        if (vaultLost) Notice(
                            stringResource(R.string.notice_vault_lost), stringResource(R.string.notice_reconnect), onAction = pickVault,
                        )
                        crash?.let { report ->
                            Notice(
                                stringResource(R.string.notice_crash), stringResource(R.string.notice_report),
                                onAction = {
                                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Inkvault", report))
                                    android.widget.Toast.makeText(context, R.string.notice_report_copied, android.widget.Toast.LENGTH_LONG).show()
                                    uriHandler.openUri(dev.martinvergara.pizarra.CrashLog.ISSUES_URL)
                                    dev.martinvergara.pizarra.CrashLog.clear(context); crash = null
                                },
                                dismiss = stringResource(R.string.action_dismiss),
                                onDismiss = { dev.martinvergara.pizarra.CrashLog.clear(context); crash = null },
                            )
                        }
                        for (entry in orphans.take(3)) {
                            Notice(
                                stringResource(R.string.notice_recovered, entry.name.ifBlank { "—" }), stringResource(R.string.notice_open),
                                onAction = { onOpen(DrawingRef(dev.martinvergara.pizarra.editor.EditorViewModel.RECOVERY_PREFIX + entry.key, entry.name, "", entry.time)) },
                                dismiss = stringResource(R.string.recover_discard),
                                onDismiss = { scope.launch { journal.clear(entry.key); orphans = journal.orphans() } },
                            )
                        }
                        if (showSupport) Notice(
                            stringResource(R.string.notice_support), stringResource(R.string.settings_support),
                            onAction = { uriHandler.openUri("https://ko-fi.com/kbzonzito"); onUpdateSettings { it.copy(supportCardDone = true) } },
                            dismiss = stringResource(R.string.notice_support_never),
                            onDismiss = { onUpdateSettings { it.copy(supportCardDone = true) } },
                        )
                    }
                }
                if (!vm.loading && vm.drawings.isEmpty()) {
                    // In the list, not over it, so it never collides with the welcome card
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                            EmptyState(Modifier.padding(horizontal = 24.dp), hasVault = settings.vaultUri != null, error = vm.error, onConnect = pickVault)
                        }
                    }
                } else if (!vm.loading && sorted.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(R.string.gallery_nothing_here),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        )
                    }
                }
                if (pinned.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h-pinned") { SectionLabel(stringResource(R.string.gallery_pinned), Modifier.animateItem()) }
                    items(pinned, key = { it.uri }) { ref -> card(ref, Modifier.animateItem()) }
                    if (rest.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "h-all") { SectionLabel(stringResource(R.string.gallery_all), Modifier.animateItem()) }
                    }
                }
                items(rest, key = { it.uri }) { ref -> card(ref, Modifier.animateItem()) }
            }
        }

        // Everything you tap lives at the bottom, within reach of the thumb
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 4.dp) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.gallery_search)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = { IconButton(onClick = { query = ""; searching = false }) { Icon(Icons.Outlined.Close, stringResource(R.string.action_close)) } },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
            if (drawingFolders.size > 1) {
                FolderChips(drawingFolders, folderFilter, onSelect = { folderFilter = it })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val small = @Composable {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = onOpenSettings, modifier = Modifier.size(56.dp)) {
                            Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                        }
                        FilledTonalIconButton(onClick = { searching = !searching }, modifier = Modifier.size(56.dp)) {
                            Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.gallery_search))
                        }
                        Box {
                            FilledTonalIconButton(onClick = { sortMenu = true }, modifier = Modifier.size(56.dp)) {
                                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = stringResource(R.string.gallery_sort))
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                listOf(GallerySort.Recent to R.string.sort_recent, GallerySort.Opened to R.string.sort_opened, GallerySort.Name to R.string.sort_name, GallerySort.Oldest to R.string.sort_oldest).forEach { (v, l) ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(l)) },
                                        onClick = { onUpdateSettings { st -> st.copy(gallerySort = v) }; sortMenu = false },
                                        leadingIcon = { if (settings.gallerySort == v) Icon(Icons.Outlined.Check, null) },
                                    )
                                }
                            }
                        }
                    }
                }
                val newButton = @Composable {
                    ExtendedFloatingActionButton(
                        onClick = onNewDrawing,
                        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        text = { Text(stringResource(R.string.gallery_new_drawing)) },
                    )
                }
                // The main action sits on the side of the hand that holds the phone
                if (hand == Hand.Right) { small(); newButton() } else { newButton(); small() }
            }
        }
    }

    actionsFor?.let { ref ->
        ModalBottomSheet(onDismissRequest = { actionsFor = null }) {
            Column(Modifier.padding(bottom = 16.dp)) {
                Text(ref.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                val isPinned = ref.uri in settings.pinned
                SheetItem(stringResource(if (isPinned) R.string.action_unpin else R.string.action_pin)) {
                    onUpdateSettings { st -> st.copy(pinned = if (isPinned) st.pinned - ref.uri else st.pinned + ref.uri) }
                    actionsFor = null
                }
                SheetItem(stringResource(R.string.menu_rename)) { renaming = ref; actionsFor = null }
                SheetItem(stringResource(R.string.action_move)) { moving = ref; actionsFor = null }
                SheetItem(stringResource(R.string.action_duplicate)) { vm.duplicate(ref); actionsFor = null }
                if (settings.vaultUri != null) {
                    SheetItem(stringResource(R.string.menu_copy_embed)) {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Obsidian", dev.martinvergara.pizarra.launch.ObsidianLinks.embed(ref)))
                        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, R.string.link_copied, android.widget.Toast.LENGTH_SHORT).show()
                        actionsFor = null
                    }
                    SheetItem(stringResource(R.string.menu_open_obsidian)) {
                        dev.martinvergara.pizarra.launch.ObsidianLinks.openUri(settings.vaultUri, ref)?.let { uri ->
                            try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
                            catch (_: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(context, R.string.no_obsidian, android.widget.Toast.LENGTH_SHORT).show() }
                        }
                        actionsFor = null
                    }
                }
                SheetItem(stringResource(R.string.action_delete)) { deleting = ref; actionsFor = null }
            }
        }
    }
    renaming?.let { ref ->
        var name by remember(ref) { mutableStateOf(ref.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.menu_rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(ref, name) { followPin(ref, it) }; renaming = null }) { Text(stringResource(R.string.action_done)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    deleting?.let { ref ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title, ref.name)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = { TextButton(onClick = {
                vm.delete(ref)
                if (ref.uri in settings.pinned) onUpdateSettings { st -> st.copy(pinned = st.pinned - ref.uri) }
                deleting = null
            }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    moving?.let { ref ->
        MoveSheet(ref, vm.folders, onDismiss = { moving = null }) { folder ->
            vm.move(ref, folder) { followPin(ref, it) }
            moving = null
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
    )
}

@Composable
private fun folderLabel(folder: String) = if (folder.isEmpty()) stringResource(R.string.folder_root) else folder.substringAfterLast('/')

/** Filter by folder, at the bottom with the other controls. */
@Composable
private fun FolderChips(folders: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        item {
            FilterChip(selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.folder_all)) })
        }
        items(folders, key = { it }) { f ->
            FilterChip(
                selected == f,
                onClick = { onSelect(if (selected == f) null else f) },
                label = { Text(folderLabel(f)) },
                leadingIcon = { Icon(Icons.Outlined.Folder, null, Modifier.size(18.dp)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveSheet(ref: DrawingRef, folders: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var newFolder by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(stringResource(R.string.move_title, ref.name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(folders.filter { it != ref.folder }, key = { it }) { f ->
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawingCard(ref: DrawingRef, thumb: android.graphics.Bitmap?, pinned: Boolean, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        modifier.sharedDrawing(ref.uri).clip(RoundedCornerShape(20.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).padding(8.dp).clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            if (thumb != null) {
                Image(thumb.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Squiggle(Modifier.size(width = 64.dp, height = 28.dp), animate = false)
            }
            if (pinned) {
                Icon(
                    Icons.Filled.PushPin, stringResource(R.string.gallery_pinned),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp),
                )
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            Text(ref.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val date = DateUtils.getRelativeTimeSpanString(ref.lastModified, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
            Text(
                if (ref.folder.isNotEmpty()) "$date · ${ref.folder}" else date,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SheetItem(text: String, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp))
}


@Composable
private fun Onboarding(modifier: Modifier, onHelp: () -> Unit, onDismiss: () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.onboarding_body), style = MaterialTheme.typography.bodyMedium)
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onHelp) { Text(stringResource(R.string.help_title)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.onboarding_ok)) }
            }
        }
    }
}

/** A card above the drawings: something that needs a look, with one action. */
@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit, dismiss: String? = null, onDismiss: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.End)) {
                if (dismiss != null && onDismiss != null) TextButton(onClick = onDismiss) { Text(dismiss) }
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier, hasVault: Boolean, error: String?, onConnect: () -> Unit) {
    Column(modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Squiggle(Modifier.size(width = 160.dp, height = 64.dp))
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.gallery_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            error ?: stringResource(if (hasVault) R.string.gallery_empty_vault else R.string.gallery_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!hasVault) {
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onConnect) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.gallery_connect_vault))
            }
        }
    }
}

/** A hand-drawn line that draws itself when the gallery opens. */
@Composable
private fun Squiggle(modifier: Modifier, animate: Boolean = true) {
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow))
    }
    val color = MaterialTheme.colorScheme.primary.copy(alpha = if (animate) 1f else 0.35f)
    Canvas(modifier.graphicsLayer { alpha = 0.4f + 0.6f * progress.value }) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0.04f * w, 0.62f * h)
            cubicTo(0.18f * w, 0.05f * h, 0.30f * w, 1.0f * h, 0.46f * w, 0.48f * h)
            cubicTo(0.60f * w, 0.02f * h, 0.70f * w, 0.95f * h, 0.84f * w, 0.42f * h)
            quadraticTo(0.90f * w, 0.25f * h, 0.96f * w, 0.36f * h)
        }
        val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
        val partial = Path()
        measure.getSegment(0f, measure.length * progress.value, partial, true)
        drawPath(partial, color, style = Stroke(width = (h / 10), cap = StrokeCap.Round))
        if (progress.value > 0.98f) drawCircle(color, radius = h / 12, center = Offset(0.96f * w, 0.36f * h))
    }
}
