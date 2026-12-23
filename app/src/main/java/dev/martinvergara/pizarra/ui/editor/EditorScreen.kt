package dev.martinvergara.pizarra.ui.editor

import dev.martinvergara.pizarra.storage.folderOf
import dev.martinvergara.pizarra.ui.dock.penSetNames
import dev.martinvergara.pizarra.ui.components.shareFiles
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import dev.martinvergara.pizarra.ui.theme.isCanvasDark
import dev.martinvergara.pizarra.ui.theme.TintaIcons
import dev.martinvergara.pizarra.ui.home.label
import dev.martinvergara.pizarra.ui.home.WideLayout
import dev.martinvergara.pizarra.ui.dock.toolDockLength
import dev.martinvergara.pizarra.ui.dock.overDock
import dev.martinvergara.pizarra.ui.dock.ToolDock
import dev.martinvergara.pizarra.ui.dock.DockIcon
import dev.martinvergara.pizarra.ui.dock.DockGroup
import dev.martinvergara.pizarra.ui.dock.DockEdge
import dev.martinvergara.pizarra.ui.dock.DockButton
import dev.martinvergara.pizarra.ui.components.Segments
import dev.martinvergara.pizarra.ui.NEW_DRAWING
import dev.martinvergara.pizarra.settings.PenPreset
import dev.martinvergara.pizarra.settings.Pattern
import dev.martinvergara.pizarra.settings.DockSide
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
    val canvas = remember { CanvasHolder() }

    Box(Modifier.fillMaxSize()) {
        when {
            vm.loadError != null -> LoadError(vm.loadError!!, leave)
            // The paper is there from the first frame; the drawing appears on it when it has loaded
            else -> {
                val settings = LocalAppSettings.current
                val folder = vm.folder ?: remember(path) { path?.let { folderOf(it, settings.vaultUri) } }
                Box(Modifier.fillMaxSize().sharedDrawing(path ?: NEW_DRAWING.takeIf { !shared }, isEditor = true).background(Color(settings.paper(settings.isCanvasDark(), folder).sheet))) {
                    if (editor != null) EditorCanvas(vm, editor, canvas)
                }
                if (editor != null) Editor(vm, editor, canvas, leave, onUpdateSettings)
            }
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

/** The canvas view and what it reports, shared by the canvas and the controls over it. */
private class CanvasHolder {
    var view by mutableStateOf<CanvasView?>(null)
    var drawing by mutableStateOf(false)
}

@Composable
private fun EditorCanvas(vm: EditorViewModel, state: EditorState, holder: CanvasHolder) {
    val settings = LocalAppSettings.current
    val dark = settings.isCanvasDark()
    val paper = settings.paper(dark, vm.folder)
    vm.renderer.dark = dark
    vm.renderer.paper = paper
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val wide = LocalConfiguration.current.screenWidthDp.dp >= WideLayout
    val reserved = with(LocalDensity.current) { (if (!wide) 150.dp else if (settings.dockSide == DockSide.Side) 0.dp else 88.dp).toPx() }
    val label = pluralStringResource(R.plurals.canvas_description, state.scene.visible.size, state.scene.visible.size)
    AndroidView(
        factory = { ctx ->
            CanvasView(ctx, state, vm.renderer).also { view ->
                holder.view = view
                view.reserved = reserved
                view.onDrawingChanged = { holder.drawing = it }
                view.onEditText = { e -> state.editingText = e; view.redraw() }
                view.onOpenLink = { link -> openLink(ctx, vm.vaultUri, link) }
            }
        },
        update = { view ->
            view.stylusMode = settings.stylusMode
            view.penButton = settings.penButton
            view.paper = paper
            view.reserved = reserved
            view.pattern = settings.pattern(vm.folder)
            view.haptics = settings.haptics
            view.penDoubleUndo = settings.penDoubleUndo
            view.pressureGamma = settings.pressureCurve.gamma
            view.shapeRecognition = settings.shapeRecognition
            view.contentDescription = label
            state.snapToGrid = settings.snapToGrid
            view.accentColor = accent
            view.redraw()
        },
        modifier = Modifier.fillMaxSize(),
    )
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
private fun Editor(vm: EditorViewModel, state: EditorState, holder: CanvasHolder, onBack: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val settings = LocalAppSettings.current
    val hand = settings.hand
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showProperties by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val canvasView = holder.view
    val drawing = holder.drawing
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

    val canvasDark = settings.isCanvasDark()
    val redraw: () -> Unit = { holder.view?.redraw() }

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

    // The pen in the hand is one of the saved ones: its color and width are kept with it
    val pens = settings.penPresets
    fun hold(i: Int) {
        val pen = pens.getOrNull(i) ?: return
        state.penIndex = i
        state.penKind = pen.kind
        state.currentPenStyle = state.currentPenStyle.copy(strokeColor = pen.color, strokeWidth = pen.width)
    }
    remember(state) { hold(state.penIndex.coerceIn(0, pens.lastIndex)); state }
    val held = PenPreset(state.penKind, state.currentPenStyle.strokeColor, state.currentPenStyle.strokeWidth)
    LaunchedEffect(held) {
        val i = state.penIndex
        onUpdateSettings { s -> if (s.penPresets.getOrNull(i).let { it == null || it == held }) s else s.copy(penPresets = s.penPresets.toMutableList().also { it[i] = held }) }
    }
    val selectPen: (Int) -> Unit = { i ->
        if (state.tool == Tool.Pen && i == state.penIndex) showProperties = !showProperties else {
            showProperties = false
            hold(i)
            state.tool = Tool.Pen
            state.selection = emptySet()
            redraw()
            tick()
        }
    }
    val arrangePens: (List<PenPreset>, Int) -> Unit = { list, index ->
        val before = pens.getOrNull(state.penIndex)
        state.penIndex = index.coerceIn(0, list.lastIndex)
        list[state.penIndex].let { pen ->
            if (pen != before) {
                state.penKind = pen.kind
                state.currentPenStyle = state.currentPenStyle.copy(strokeColor = pen.color, strokeWidth = pen.width)
            }
        }
        onUpdateSettings { s -> s.copy(penPresets = list) }
    }
    val sets = settings.currentPenSets
    val setNames = penSetNames(sets)
    val selectSet: (Int) -> Unit = { i ->
        val pen = sets[i].pens.first()
        onUpdateSettings { it.withPenSet(i) }
        // The new set's first pen goes to the hand; the settings change before it is noted there
        state.penIndex = 0
        state.penKind = pen.kind
        state.currentPenStyle = state.currentPenStyle.copy(strokeColor = pen.color, strokeWidth = pen.width)
        state.tool = Tool.Pen
        tick()
        redraw()
    }
    LaunchedEffect(state.tool) { if (state.tool == Tool.Shapes || state.tool == Tool.Arrow) state.shapeTool = state.tool }

    BackHandler {
        when {
            showProperties -> showProperties = false
            state.selection.isNotEmpty() -> { state.selection = emptySet(); redraw() }
            else -> onBack()
        }
    }

    // Fade the controls while the pen draws, so nothing hides the stroke
    val uiAlpha by animateFloatAsState(if (drawing && settings.autoHideUi) 0.12f else 1f, tween(if (drawing) 450 else 200), label = "ui")
    val menuButton = @Composable { DockButton(TintaIcons.More, stringResource(R.string.editor_menu)) { showMenu = true } }
    val fitButton = @Composable {
        DockButton(TintaIcons.Fit, stringResource(R.string.editor_reset_view)) { canvasView?.fitToContent() }
        // Says that lines come out straight, and undoes it
        if (state.ruler && state.tool == Tool.Pen) DockButton(TintaIcons.Ruler, stringResource(R.string.editor_ruler_off)) { state.ruler = false; tick() }
    }
    val backButton = @Composable { DockButton(TintaIcons.Back, stringResource(R.string.editor_back), onClick = onBack) }
    val history = @Composable {
        DockGroup {
            DockIcon(TintaIcons.Undo, stringResource(R.string.editor_undo), state.canUndo, state::undo)
            DockIcon(TintaIcons.Redo, stringResource(R.string.editor_redo), state.canRedo, state::redo)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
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
                shape = MaterialTheme.shapes.large,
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
                    renderer = vm.renderer,
                    presets = pens,
                    onPen = { i -> hold(i); redraw() },
                    onPresetsChange = arrangePens,
                    recentColors = settings.recentColors,
                    onCustomColor = { c -> onUpdateSettings { s -> s.copy(recentColors = (listOf(c) + s.recentColors.filterNot { it.equals(c, true) }).take(8)) } },
                    sets = sets, set = settings.penSet, onSet = selectSet, onUpdateSettings = onUpdateSettings,
                )
            }
        }

        val right = hand == Hand.Right
        val tools = @Composable { edge: DockEdge, slots: Int ->
            ToolDock(state, pens, slots, vm.renderer, edge, onPen = selectPen, onTool = selectTool, onPensChange = arrangePens,
                onWidth = { w -> state.currentPenStyle = state.currentPenStyle.copy(strokeWidth = w); redraw() }, sets = setNames, set = settings.penSet, onSet = selectSet)
        }
        if (wide && settings.dockSide == DockSide.Side) {
            // Tools in the middle of the free hand's edge, navigation in its corner
            val edge = if (right) Alignment.CenterStart else Alignment.CenterEnd
            val slots = if (maxHeight >= toolDockLength(5) + 160.dp) 5 else 3
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).alpha(uiAlpha)) {
                Column(Modifier.fillMaxHeight().align(edge), horizontalAlignment = if (right) Alignment.Start else Alignment.End) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                            val panel = @Composable { Box(Modifier.widthIn(max = 380.dp)) { properties() } }
                            if (right) { tools(DockEdge.Left, slots); panel() } else { panel(); tools(DockEdge.Right, slots) }
                        }
                    }
                    Row(Modifier.overDock(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (right) { backButton(); menuButton(); history(); fitButton() } else { fitButton(); history(); menuButton(); backButton() }
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter)) { selectionBar(false) }
            }
        } else if (wide) {
            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 16.dp).alpha(uiAlpha),
                verticalArrangement = Arrangement.spacedBy(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                selectionBar(false)
                properties()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val nav = @Composable { Row(Modifier.overDock(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (right) { backButton(); menuButton() } else { menuButton(); backButton() } } }
                    val view = @Composable { Row(Modifier.overDock(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (right) { history(); fitButton() } else { fitButton(); history() } } }
                    if (right) nav() else view()
                    tools(DockEdge.Bottom, 5)
                    if (right) view() else nav()
                }
            }
        } else {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(horizontal = 12.dp).padding(bottom = 16.dp).alpha(uiAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                selectionBar(false)
                Box(Modifier.padding(vertical = 10.dp)) { properties() }
                // Undo under the thumb that holds the phone; the way out on the other side
                Row(Modifier.fillMaxWidth().overDock(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (right) { backButton(); menuButton() } else { history(); fitButton() }
                    Box(Modifier.weight(1f))
                    if (right) { fitButton(); history() } else { menuButton(); backButton() }
                }
                // Room for the pen that rises
                Box(Modifier.padding(top = 26.dp)) { tools(DockEdge.Bottom, if (this@BoxWithConstraints.maxWidth - 24.dp >= toolDockLength(3)) 3 else 2) }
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
                onPattern = { p ->
                    val folder = vm.folder
                    // A folder with its own paper keeps the change to itself
                    onUpdateSettings { s -> s.folderPapers[folder]?.let { s.copy(folderPapers = s.folderPapers + (folder!! to it.copy(pattern = p))) } ?: s.copy(pattern = p) }
                },
                pattern = settings.pattern(vm.folder),
                onExportPaper = { on -> onUpdateSettings { it.copy(exportPaper = on) } },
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
                        val bytes = (if (settings.exportPaper) vm.exportPng(canvasDark, settings.paper(canvasDark, vm.folder), settings.pattern(vm.folder)) else vm.exportPng(canvasDark)) ?: return@launch
                        shareFiles(context, listOf(vm.title + ".png" to bytes), "image/png")
                    }
                },
                onExportSvg = {
                    scope.launch {
                        val svg = vm.exportSvg() ?: return@launch
                        shareFiles(context, listOf(vm.title + ".svg" to svg.encodeToByteArray()), "image/svg+xml")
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
                        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { text = "[[$note]]" }.padding(horizontal = 8.dp, vertical = 10.dp),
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
private fun SelectionActions(state: EditorState, vertical: Boolean, onStyle: () -> Unit, redraw: () -> Unit, onCopy: () -> Unit, onText: () -> Unit, onLink: () -> Unit) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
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
                shape = MaterialTheme.shapes.large,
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
    onPattern: (Pattern) -> Unit,
    pattern: Pattern,
    onExportPaper: (Boolean) -> Unit,
    onToggleSnap: () -> Unit,
    onPaste: () -> Unit,
    onExportPng: () -> Unit,
    onExportSvg: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    var name by remember(title) { mutableStateOf(title) }
    val settings = LocalAppSettings.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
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
            Row(
                Modifier.fillMaxWidth().toggleable(settings.exportPaper, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onExportPaper).padding(start = 40.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.menu_export_paper), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(settings.exportPaper, null, Modifier.padding(vertical = 8.dp))
            }
            MenuItem(stringResource(R.string.menu_export_svg)) { onExportSvg(); onDismiss() }
            MenuItem(stringResource(R.string.menu_select_all)) { onSelectAll(); onDismiss() }
            MenuItem(stringResource(R.string.menu_fit)) { onFit(); onDismiss() }
            Text(stringResource(R.string.style_pattern), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 8.dp))
            Segments(Pattern.entries, pattern, { stringResource(it.label) }, Modifier.padding(horizontal = 24.dp), onPattern)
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
