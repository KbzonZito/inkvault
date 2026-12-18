package dev.martinvergara.pizarra.ui.editor

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.ArrowOutward
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ControlPointDuplicate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.FlipToFront
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.AlignHorizontalLeft
import androidx.compose.material.icons.outlined.AlignHorizontalCenter
import androidx.compose.material.icons.outlined.AlignHorizontalRight
import androidx.compose.material.icons.outlined.AlignVerticalTop
import androidx.compose.material.icons.outlined.AlignVerticalCenter
import androidx.compose.material.icons.outlined.AlignVerticalBottom
import androidx.compose.material.icons.outlined.HorizontalDistribute
import androidx.compose.material.icons.outlined.VerticalDistribute
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.foundation.layout.heightIn
import dev.martinvergara.pizarra.launch.ObsidianLinks
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.editor.CanvasView
import dev.martinvergara.pizarra.editor.EditorState
import dev.martinvergara.pizarra.editor.EditorViewModel
import dev.martinvergara.pizarra.editor.SaveStatus
import dev.martinvergara.pizarra.editor.Tool
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.ui.sharedDrawing
import dev.martinvergara.pizarra.settings.CanvasTheme
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.ui.components.rememberTick
import dev.martinvergara.pizarra.ui.theme.isDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private val Tool.icon: ImageVector
    @Composable get() = when (this) {
        Tool.Select -> Icons.Outlined.HighlightAlt
        Tool.Pen -> Icons.Outlined.Draw
        Tool.Shapes -> Icons.Outlined.Category
        Tool.Arrow -> Icons.Outlined.ArrowOutward
        Tool.Text -> Icons.Outlined.TextFields
        Tool.Eraser -> ImageVector.vectorResource(R.drawable.ic_eraser)
    }

private val Tool.label: Int
    get() = when (this) {
        Tool.Select -> R.string.tool_select
        Tool.Pen -> R.string.tool_pen
        Tool.Shapes -> R.string.tool_shapes
        Tool.Arrow -> R.string.tool_arrow
        Tool.Text -> R.string.tool_text
        Tool.Eraser -> R.string.tool_eraser
    }

/** Wide screens (tablet in landscape) get a vertical toolbar on the free hand's edge. */
private val WideLayout = 840.dp

@Composable
fun EditorScreen(path: String?, shared: Boolean = false, onBack: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val vm: EditorViewModel = viewModel()
    LaunchedEffect(path) { vm.open(path, shared) }
    val editor = vm.editor
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> vm.save()
                Lifecycle.Event.ON_RESUME -> vm.onResume()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val leave: () -> Unit = { vm.save(); onBack() }

    Box(Modifier.fillMaxSize().sharedDrawing(path, isEditor = true).background(MaterialTheme.colorScheme.surface)) {
        when {
            vm.loadError != null -> LoadError(vm.loadError!!, leave)
            editor != null -> Editor(vm, editor, leave, onUpdateSettings)
        }
    }

    vm.recoverable?.let { entry ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.recover_title)) },
            text = {
                Text(stringResource(R.string.recover_body, android.text.format.DateUtils.formatDateTime(LocalContext.current, entry.time, android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH)))
            },
            confirmButton = { TextButton(onClick = vm::recover) { Text(stringResource(R.string.recover_yes)) } },
            dismissButton = { TextButton(onClick = vm::discardRecovery) { Text(stringResource(R.string.recover_discard)) } },
        )
    }

    if (vm.conflict) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.conflict_title)) },
            text = { Text(stringResource(R.string.conflict_body)) },
            confirmButton = { TextButton(onClick = vm::reload) { Text(stringResource(R.string.conflict_reload)) } },
            dismissButton = {
                Row {
                    TextButton(onClick = vm::saveAsCopy) { Text(stringResource(R.string.conflict_copy)) }
                    TextButton(onClick = vm::overwrite) { Text(stringResource(R.string.conflict_overwrite)) }
                }
            },
        )
    }
}

@Composable
private fun LoadError(message: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.editor_open_failed), style = MaterialTheme.typography.titleLarge)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.editor_back)) }
    }
}

@Composable
private fun Editor(vm: EditorViewModel, state: EditorState, onBack: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val settings = LocalAppSettings.current
    val hand = settings.hand
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var drawing by remember { mutableStateOf(false) }
    var showProperties by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var canvasView by remember { mutableStateOf<CanvasView?>(null) }
    var linking by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var photoUri by remember { mutableStateOf<android.net.Uri?>(null) }
    // Images go in the middle of what you're looking at
    val viewCenter: () -> dev.martinvergara.pizarra.scene.Vec? = { canvasView?.let { v -> state.toScene(v.width / 2f, v.height / 2f) } }
    val insertFrom: (android.net.Uri) -> Unit = { uri ->
        scope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null }
            }
            if (bytes == null || !vm.insertImage(bytes, viewCenter())) android.widget.Toast.makeText(context, R.string.image_failed, android.widget.Toast.LENGTH_SHORT).show()
            canvasView?.redraw()
        }
    }
    val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(insertFrom) }
    val takePhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok -> if (ok) photoUri?.let(insertFrom) }

    val canvasDark = when (settings.canvasTheme) {
        CanvasTheme.FollowApp -> settings.isDark()
        CanvasTheme.Light -> false
        CanvasTheme.Dark -> true
    }
    vm.renderer.dark = canvasDark
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val gridColor = MaterialTheme.colorScheme.outlineVariant.toArgb()
    val redraw: () -> Unit = { canvasView?.redraw() }

    val selectTool: (Tool) -> Unit = {
        if (it == state.tool) showProperties = !showProperties else {
            // Another tool's options would be the wrong ones; close them
            showProperties = false
            state.tool = it
            state.selection = emptySet()
            redraw()
            tick()
        }
    }

    BackHandler {
        when {
            showProperties -> showProperties = false
            state.selection.isNotEmpty() -> { state.selection = emptySet(); redraw() }
            else -> onBack()
        }
    }

    // Fade the controls while the pen draws, so nothing hides the stroke
    val uiAlpha by animateFloatAsState(if (drawing && settings.autoHideUi) 0.12f else 1f, tween(if (drawing) 450 else 200), label = "ui")
    val menuButton = @Composable { RoundButton(Icons.Outlined.MoreVert, stringResource(R.string.editor_menu)) { showMenu = true } }
    val fitButton = @Composable { RoundButton(Icons.Outlined.CenterFocusStrong, stringResource(R.string.editor_reset_view)) { canvasView?.fitToContent() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val canvasLabel = pluralStringResource(R.plurals.canvas_description, state.scene.visible.size, state.scene.visible.size)
        AndroidView(
            factory = { ctx ->
                CanvasView(ctx, state, vm.renderer).also { view ->
                    canvasView = view
                    view.onDrawingChanged = { drawing = it }
                    view.onEditText = { e -> state.editingText = e; view.redraw() }
                    view.onOpenLink = { link -> openLink(ctx, vm.vaultUri, link) }
                    view.post { view.fitToContent(animate = false) }
                }
            },
            update = { view ->
                view.stylusMode = settings.stylusMode
                view.penButton = settings.penButton
                view.showGrid = settings.grid
                view.haptics = settings.haptics
                view.penDoubleUndo = settings.penDoubleUndo
                view.pressureGamma = settings.pressureCurve.gamma
                view.shapeRecognition = settings.shapeRecognition
                view.contentDescription = canvasLabel
                state.snapToGrid = settings.snapToGrid
                view.accentColor = accent
                view.gridColor = gridColor
                view.redraw()
            },
            modifier = Modifier.fillMaxSize(),
        )

        // An open panel closes with a touch anywhere else; that touch does nothing on the canvas
        if (showProperties) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        showProperties = false
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                },
            )
        }

        SaveIndicator(vm.status, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 8.dp).alpha(uiAlpha))
        if (vm.newerFormat) {
            // A file from a newer plugin: look first, so nothing it holds gets lost by accident
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 48.dp, start = 16.dp, end = 16.dp).widthIn(max = 560.dp),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.newer_format), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
                    TextButton(onClick = { vm.editAnyway(); redraw() }) { Text(stringResource(R.string.newer_format_edit)) }
                }
            }
        }

        val wide = maxWidth >= WideLayout
        val history = @Composable { vertical: Boolean -> HistoryButtons(state, vertical) }
        val selectionBar = @Composable { vertical: Boolean ->
            AnimatedVisibility(
                state.selection.isNotEmpty() && state.editingText == null,
                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                exit = fadeOut() + scaleOut(targetScale = 0.9f),
            ) {
                SelectionActions(state, vertical, onStyle = { showProperties = !showProperties }, redraw = redraw, onText = { canvasView?.writeInSelection() }, onLink = { linking = true }, onCopy = {
                    state.selectionAsClipboard()?.let { json ->
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Excalidraw", json))
                        // Android 13+ confirms copies itself
                        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
        val properties = @Composable {
            AnimatedVisibility(
                showProperties && state.editingText == null,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
            ) {
                PropertiesPanel(
                    state, onClose = { showProperties = false }, redraw = redraw,
                    presets = settings.penPresets,
                    onPresetsChange = { list -> onUpdateSettings { s -> s.copy(penPresets = list) } },
                    recentColors = settings.recentColors,
                    onCustomColor = { c -> onUpdateSettings { s -> s.copy(recentColors = (listOf(c) + s.recentColors.filterNot { it.equals(c, true) }).take(8)) } },
                )
            }
        }

        if (wide) {
            val edge = if (hand == Hand.Right) Alignment.CenterStart else Alignment.CenterEnd
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).alpha(uiAlpha)) {
                val side = if (hand == Hand.Right) Alignment.Start else Alignment.End
                Column(Modifier.fillMaxHeight().align(edge), horizontalAlignment = side) {
                    // Tools in the middle of the free hand's edge, navigation in its corner
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val toolbar = @Composable { Toolbar(state.tool, selectTool, vertical = true) }
                            val panel = @Composable { Box(Modifier.widthIn(max = 380.dp)) { properties() } }
                            if (hand == Hand.Right) { toolbar(); panel() } else { panel(); toolbar() }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (hand == Hand.Right) { BackButton(onBack); menuButton(); history(false); fitButton() }
                        else { fitButton(); history(false); menuButton(); BackButton(onBack) }
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter)) { selectionBar(false) }
            }
        } else {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(horizontal = 12.dp, vertical = 10.dp).alpha(uiAlpha),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                selectionBar(false)
                properties()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val nav = @Composable { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { if (hand == Hand.Right) { menuButton(); BackButton(onBack) } else { BackButton(onBack); menuButton() } } }
                    if (hand == Hand.Right) history(false) else nav()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { fitButton() }
                    if (hand == Hand.Right) nav() else history(false)
                }
                Toolbar(state.tool, selectTool, vertical = false)
            }
        }

        state.editingText?.let { editing ->
            TextEditor(
                element = editing,
                onChange = { text ->
                    val (w, h) = state.metrics.measure(text.ifEmpty { " " }, editing.fontFamily, editing.fontSize, editing.lineHeight)
                    var updated = editing.copy(text = text, originalText = text, width = w, height = h)
                    editing.containerId?.let { cid ->
                        state.scene.byId(cid)?.let { c ->
                            val wrapped = state.metrics.wrap(text, editing.fontFamily, editing.fontSize, state.maxTextWidth(c))
                            val (ww, hh) = state.metrics.measure(wrapped.ifEmpty { " " }, editing.fontFamily, editing.fontSize, editing.lineHeight)
                            updated = updated.copy(text = wrapped, width = ww, height = hh, x = c.x + (c.width - ww) / 2, y = c.y + (c.height - hh) / 2)
                        }
                    }
                    state.editingText = updated
                    redraw()
                },
                onDone = { text -> state.finishTextEdit(state.editingText ?: editing, text); redraw() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (linking) {
            LinkDialog(
                initial = state.selectionLink.orEmpty(),
                notes = { vm.notes() },
                onDismiss = { linking = false },
                onSave = { state.setLink(it); linking = false; redraw() },
            )
        }
        if (showHistory) {
            VersionHistorySheet(vm, onDismiss = { showHistory = false }, onRestore = { vm.restore(it); showHistory = false; redraw() })
        }

        if (showMenu) {
            EditorMenu(
                title = vm.title,
                onDismiss = { showMenu = false },
                hasLocked = state.hasLocked,
                isVault = vm.vaultUri != null,
                onUnlockAll = { state.unlockAll(); state.tool = Tool.Select; redraw() },
                onInsertImage = { pickImage.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onTakePhoto = {
                    val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = java.io.File(dir, "photo-${System.currentTimeMillis()}.jpg")
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", file)
                    photoUri = uri
                    try { takePhoto.launch(uri) } catch (_: Exception) { android.widget.Toast.makeText(context, R.string.no_camera, android.widget.Toast.LENGTH_SHORT).show() }
                },
                onCopyLink = {
                    scope.launch {
                        val ref = vm.ensureSaved() ?: return@launch
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Obsidian", ObsidianLinks.embed(ref)))
                        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, R.string.link_copied, android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenInObsidian = {
                    scope.launch {
                        val ref = vm.ensureSaved() ?: return@launch
                        val uri = ObsidianLinks.openUri(vm.vaultUri, ref) ?: return@launch
                        openExternal(context, uri)
                    }
                },
                onHistory = { showHistory = true },
                onRename = vm::rename,
                onSelectAll = { state.tool = Tool.Select; state.selectAll(); redraw() },
                onFit = { canvasView?.fitToContent() },
                onToggleGrid = { onUpdateSettings { s -> s.copy(grid = !s.grid) } },
                onToggleSnap = { onUpdateSettings { s -> s.copy(snapToGrid = !s.snapToGrid) } },
                onPaste = {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    val view = canvasView
                    val pasted = text != null && view != null && state.paste(text, state.toScene(view.width / 2f, view.height / 2f))
                    if (pasted) { state.tool = Tool.Select; redraw() }
                    else android.widget.Toast.makeText(context, R.string.paste_empty, android.widget.Toast.LENGTH_SHORT).show()
                },
                onExportPng = {
                    scope.launch {
                        val bytes = vm.exportPng(canvasDark) ?: return@launch
                        share(context, vm.title + ".png", "image/png", bytes)
                    }
                },
                onExportSvg = {
                    scope.launch {
                        val svg = vm.exportSvg() ?: return@launch
                        share(context, vm.title + ".svg", "image/svg+xml", svg.encodeToByteArray())
                    }
                },
            )
        }
    }
}

private fun openExternal(context: android.content.Context, uri: android.net.Uri) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(context, if (uri.scheme == "obsidian") R.string.no_obsidian else R.string.no_app_for_link, android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openLink(context: android.content.Context, vaultUri: String?, link: String) {
    val uri = ObsidianLinks.forElementLink(vaultUri, link)
    if (uri == null) android.widget.Toast.makeText(context, R.string.no_app_for_link, android.widget.Toast.LENGTH_SHORT).show()
    else openExternal(context, uri)
}

/** Link the selection to a note of the vault (searchable) or to a web address. */
@Composable
private fun LinkDialog(initial: String, notes: suspend () -> List<String>, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var all by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) { all = notes() }
    val query = text.removePrefix("[[").removeSuffix("]]").trim()
    val matches = if (query.isEmpty() || query.contains("://")) all.take(5)
        else all.filter { it.contains(query, ignoreCase = true) }.sortedBy { !it.substringAfterLast('/').startsWith(query, true) }.take(5)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.link_hint)) })
                for (note in matches) {
                    Text(
                        note.substringAfterLast('/'),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { text = "[[$note]]" }.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.action_done)) } },
        dismissButton = {
            Row {
                if (initial.isNotEmpty()) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.link_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** Local copies of this drawing: tap one to bring it back (undoable). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionHistorySheet(vm: EditorViewModel, onDismiss: () -> Unit, onRestore: (dev.martinvergara.pizarra.storage.LocalHistory.Version) -> Unit) {
    var versions by remember { mutableStateOf<List<dev.martinvergara.pizarra.storage.LocalHistory.Version>?>(null) }
    var confirm by remember { mutableStateOf<dev.martinvergara.pizarra.storage.LocalHistory.Version?>(null) }
    LaunchedEffect(Unit) { versions = vm.versions() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Text(stringResource(R.string.history_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
            val list = versions
            if (list != null && list.isEmpty()) {
                Text(stringResource(R.string.history_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list.orEmpty().size) { i ->
                    val v = list!![i]
                    val time = android.text.format.DateUtils.formatDateTime(
                        androidx.compose.ui.platform.LocalContext.current, v.time,
                        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_MONTH,
                    )
                    MenuItem("$time · ${android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, v.size)}") { confirm = v }
                }
            }
        }
    }
    confirm?.let { v ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.history_restore_title)) },
            text = { Text(stringResource(R.string.history_restore_body)) },
            confirmButton = { TextButton(onClick = { onRestore(v); confirm = null }) { Text(stringResource(R.string.history_restore)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun share(context: android.content.Context, name: String, mime: String, bytes: ByteArray) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, name.replace(Regex("""[\\/:*?"<>|]"""), "-"))
    file.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
private fun SaveIndicator(status: SaveStatus, modifier: Modifier) {
    // Speaks up while saving or when something failed; "saved" flashes briefly
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        visible = status == SaveStatus.Saving || status == SaveStatus.Error
        if (status == SaveStatus.Saved && visible.not()) {
            visible = true; delay(1200); visible = false
        }
    }
    AnimatedVisibility(visible, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val (icon, text) = when (status) {
                    SaveStatus.Saving -> Icons.Outlined.CloudSync to R.string.status_saving
                    SaveStatus.Error -> Icons.Outlined.CloudOff to R.string.status_error
                    else -> Icons.Outlined.CloudDone to R.string.status_saved
                }
                Icon(icon, null, Modifier.size(16.dp), tint = if (status == SaveStatus.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(text), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Toolbar(selected: Tool, onSelect: (Tool) -> Unit, vertical: Boolean) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(visible = shown, enter = fadeIn() + if (vertical) slideInHorizontally { -it / 2 } else slideInVertically { it }) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
            val buttons = @Composable { Tool.entries.forEach { ToolButton(it, it == selected, vertical) { onSelect(it) } } }
            if (vertical) Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
            else Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
        }
    }
}

/** The selected tool stretches into a pill; springs give it a little bounce. Tapping it again opens its options. */
@Composable
private fun ToolButton(tool: Tool, selected: Boolean, vertical: Boolean, onClick: () -> Unit) {
    val springy = spring<Dp>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
    val long by animateDpAsState(if (selected) 58.dp else 44.dp, springy, label = "length")
    val container by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "container")
    val content by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "content")
    val label = stringResource(tool.label)
    Box(
        Modifier
            .then(if (vertical) Modifier.size(width = 48.dp, height = long) else Modifier.size(width = long, height = 48.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(tool.icon, contentDescription = label, tint = content)
    }
}

@Composable
private fun HistoryButtons(state: EditorState, vertical: Boolean) {
    val undo = @Composable { IconButton(onClick = state::undo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.editor_undo)) } }
    val redo = @Composable { IconButton(onClick = state::redo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.editor_redo)) } }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        if (vertical) Column { undo(); redo() } else Row { undo(); redo() }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(48.dp)) { Icon(icon, label) }
}

@Composable
private fun BackButton(onBack: () -> Unit) = RoundButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.editor_back), onBack)

@Composable
private fun SelectionActions(state: EditorState, vertical: Boolean, onStyle: () -> Unit, redraw: () -> Unit, onCopy: () -> Unit, onText: () -> Unit, onLink: () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
        val sel = state.selectedElements
        val canWrite = sel.size == 1 && (sel[0].type in dev.martinvergara.pizarra.scene.ElementType.shapes || sel[0].isLinear)
        val canAlign = sel.filter { it.containerId == null }.map { it.groupIds.lastOrNull() ?: it.id }.distinct().size >= 2
        var alignMenu by remember { mutableStateOf(false) }
        val items = @Composable {
            if (canWrite) IconButton(onClick = onText) { Icon(Icons.Outlined.TextFields, stringResource(R.string.action_text)) }
            if (canAlign) Box {
                IconButton(onClick = { alignMenu = true }) { Icon(Icons.Outlined.AlignHorizontalLeft, stringResource(R.string.action_align)) }
                androidx.compose.material3.DropdownMenu(expanded = alignMenu, onDismissRequest = { alignMenu = false }) {
                    val options = listOf(
                        Triple(EditorState.Align.Left, Icons.Outlined.AlignHorizontalLeft, R.string.arrange_left),
                        Triple(EditorState.Align.CenterH, Icons.Outlined.AlignHorizontalCenter, R.string.arrange_center),
                        Triple(EditorState.Align.Right, Icons.Outlined.AlignHorizontalRight, R.string.arrange_right),
                        Triple(EditorState.Align.Top, Icons.Outlined.AlignVerticalTop, R.string.arrange_top),
                        Triple(EditorState.Align.Middle, Icons.Outlined.AlignVerticalCenter, R.string.arrange_middle),
                        Triple(EditorState.Align.Bottom, Icons.Outlined.AlignVerticalBottom, R.string.arrange_bottom),
                        Triple(EditorState.Align.SpreadH, Icons.Outlined.HorizontalDistribute, R.string.arrange_spread_h),
                        Triple(EditorState.Align.SpreadV, Icons.Outlined.VerticalDistribute, R.string.arrange_spread_v),
                    )
                    for ((how, icon, label) in options) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { Icon(icon, null) },
                            onClick = { state.align(how); alignMenu = false; redraw() },
                        )
                    }
                }
            }
            IconButton(onClick = onStyle) { Icon(Icons.Outlined.Palette, stringResource(R.string.action_style)) }
            IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.action_copy)) }
            IconButton(onClick = { state.duplicateSelection(); redraw() }) { Icon(Icons.Outlined.ControlPointDuplicate, stringResource(R.string.action_duplicate)) }
            Box {
                var more by remember { mutableStateOf(false) }
                IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.action_more)) }
                androidx.compose.material3.DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    val item = @Composable { icon: ImageVector, label: Int, action: () -> Unit ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { Icon(icon, null) },
                            onClick = { action(); redraw(); more = false },
                        )
                    }
                    val units = state.selectedElements.filter { it.containerId == null }
                    if (state.selectionIsGroup) item(Icons.Outlined.LayersClear, R.string.action_ungroup) { state.ungroup() }
                    else if (units.size > 1) item(Icons.Outlined.Layers, R.string.action_group) { state.group() }
                    if (state.selectionLocked) item(Icons.Outlined.LockOpen, R.string.action_unlock) { state.toggleLock() }
                    else item(Icons.Outlined.Lock, R.string.action_lock) { state.toggleLock() }
                    item(Icons.Outlined.Link, if (state.selectionLink != null) R.string.action_edit_link else R.string.action_link) { onLink() }
                    item(Icons.Outlined.Flip, R.string.action_flip_h) { state.flip(horizontal = true) }
                    item(Icons.Outlined.SwapVert, R.string.action_flip_v) { state.flip(horizontal = false) }
                    item(Icons.Outlined.FlipToFront, R.string.action_front) { state.bringToFront() }
                    item(Icons.Outlined.FlipToBack, R.string.action_back) { state.sendToBack() }
                }
            }
            IconButton(onClick = { state.deleteSelection(); redraw() }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error) }
        }
        if (vertical) Column(Modifier.padding(4.dp)) { items() } else Row(Modifier.padding(horizontal = 4.dp)) { items() }
    }
}

/** Text input pinned above the keyboard (thumb-friendly); the canvas shows the text live. */
@Composable
private fun TextEditor(element: Element, onChange: (String) -> Unit, onDone: (String) -> Unit, modifier: Modifier) {
    val initial = remember(element.id) { element.originalText.ifEmpty { element.text } }
    var value by remember(element.id) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(element.id) { focus.requestFocus() }
    BackHandler { onDone(value.text) }
    Surface(
        modifier.fillMaxWidth().imePadding(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; onChange(it.text) },
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text(stringResource(R.string.text_placeholder)) },
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
            )
            FilledIconButton(onClick = { onDone(value.text) }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Outlined.Check, stringResource(R.string.action_done))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorMenu(
    title: String,
    onDismiss: () -> Unit,
    hasLocked: Boolean,
    isVault: Boolean,
    onUnlockAll: () -> Unit,
    onInsertImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenInObsidian: () -> Unit,
    onHistory: () -> Unit,
    onRename: (String) -> Unit,
    onSelectAll: () -> Unit,
    onFit: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleSnap: () -> Unit,
    onPaste: () -> Unit,
    onExportPng: () -> Unit,
    onExportSvg: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    var name by remember(title) { mutableStateOf(title) }
    val settings = LocalAppSettings.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            if (renaming) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.menu_rename)) })
                    IconButton(onClick = { onRename(name); renaming = false }) { Icon(Icons.Outlined.Check, stringResource(R.string.action_done)) }
                }
            } else {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
            MenuItem(stringResource(R.string.menu_paste)) { onPaste(); onDismiss() }
            MenuItem(stringResource(R.string.menu_insert_image)) { onInsertImage(); onDismiss() }
            MenuItem(stringResource(R.string.menu_take_photo)) { onTakePhoto(); onDismiss() }
            if (isVault) {
                MenuItem(stringResource(R.string.menu_copy_embed)) { onCopyLink(); onDismiss() }
                MenuItem(stringResource(R.string.menu_open_obsidian)) { onOpenInObsidian(); onDismiss() }
            }
            MenuItem(stringResource(R.string.menu_history)) { onHistory(); onDismiss() }
            if (hasLocked) MenuItem(stringResource(R.string.menu_unlock_all)) { onUnlockAll(); onDismiss() }
            MenuItem(stringResource(R.string.menu_rename)) { renaming = true }
            MenuItem(stringResource(R.string.menu_export_png)) { onExportPng(); onDismiss() }
            MenuItem(stringResource(R.string.menu_export_svg)) { onExportSvg(); onDismiss() }
            MenuItem(stringResource(R.string.menu_select_all)) { onSelectAll(); onDismiss() }
            MenuItem(stringResource(R.string.menu_fit)) { onFit(); onDismiss() }
            MenuItem(stringResource(if (settings.grid) R.string.menu_hide_grid else R.string.menu_show_grid)) { onToggleGrid(); onDismiss() }
            MenuItem(stringResource(if (settings.snapToGrid) R.string.menu_snap_off else R.string.menu_snap_on)) { onToggleSnap(); onDismiss() }
            Text(
                stringResource(R.string.menu_gestures),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
    )
}
