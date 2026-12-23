package dev.martinvergara.pizarra.ui.home

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import dev.martinvergara.pizarra.ui.components.shareFiles
import dev.martinvergara.pizarra.settings.GallerySize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.launch.Shortcuts
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.GallerySort
import dev.martinvergara.pizarra.settings.GalleryView
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.DrawingStore
import dev.martinvergara.pizarra.ui.NEW_DRAWING
import dev.martinvergara.pizarra.ui.components.Segments
import dev.martinvergara.pizarra.ui.components.rememberTick
import dev.martinvergara.pizarra.ui.components.rememberVaultPicker
import dev.martinvergara.pizarra.ui.dock.DockHeight
import dev.martinvergara.pizarra.ui.dock.DockTab
import dev.martinvergara.pizarra.ui.dock.NavDock
import dev.martinvergara.pizarra.ui.dock.overDock
import dev.martinvergara.pizarra.ui.gallery.GalleryViewModel
import dev.martinvergara.pizarra.ui.sharedDrawing
import dev.martinvergara.pizarra.ui.theme.Motion
import dev.martinvergara.pizarra.ui.theme.TintaIcons
import dev.martinvergara.pizarra.ui.theme.isCanvasDark

/** Space the lists leave under their last item for the bar. */
val DockSpace = 132.dp

/** Screens this wide get two columns and more pens. */
val WideLayout = 840.dp

const val TAB_DRAWINGS = 0
const val TAB_FOLDERS = 1
const val TAB_STYLE = 2
const val TAB_SEARCH = 3

/** Drawings, folders, style and search: four places of one screen, with the bar over them. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    onOpen: (DrawingRef) -> Unit,
    onNewDrawing: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val vm: GalleryViewModel = viewModel()
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val tick = rememberTick()
    val dark = settings.isCanvasDark()
    SideEffect { vm.dark = dark }
    LaunchedEffect(settings.vaultUri, settings.drawingsFolder) { vm.bind(settings.vaultUri, settings.drawingsFolder) }
    // Coming back from a drawing, its save may still be under way: list when it is done
    LaunchedEffect(vm) {
        // and not while the drawing is still shrinking into its sheet
        if (!vm.drawings.isEmpty()) delay(500)
        DrawingStore.changes.collect(vm::refreshIfChanged)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var first = true
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (!first) vm.refresh(); first = false } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(vm.drawings, settings.recent, settings.pinned) {
        delay(800)
        if (!vm.loading) Shortcuts.update(context, settings.recent, settings.pinned, vm.drawings)
    }
    val pickVault = rememberVaultPicker(onUpdateSettings)

    var tab by rememberSaveable { mutableIntStateOf(TAB_DRAWINGS) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchFocus by remember { mutableIntStateOf(0) }
    var showView by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<DrawingRef?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<List<DrawingRef>>(emptyList()) }
    var paperFor by remember { mutableStateOf<String?>(null) }
    /** Drawings being picked, or null when a tap opens them. */
    var selected by remember { mutableStateOf<Set<String>?>(null) }
    val picked = remember(vm.drawings, selected) { selected?.let { s -> vm.drawings.filter { it.uri in s } }.orEmpty() }
    val scope = rememberCoroutineScope()
    val follow: (List<Pair<DrawingRef, DrawingRef>>) -> Unit = { pairs -> onUpdateSettings { it.follow(pairs) } }
    val share: (List<DrawingRef>) -> Unit = { refs -> scope.launch { shareFiles(context, vm.pictures(refs), "image/png") } }

    val folders = remember(vm.drawings) { vm.drawings.map { it.folder }.distinct().sortedBy { it.lowercase() } }
    if (folder != null && folder !in folders && !vm.loading) folder = null
    val sorted = remember(vm.drawings, folder, settings.gallerySort, settings.recent) {
        sortDrawings(if (folder == null) vm.drawings else vm.drawings.filter { it.folder == folder }, settings.gallerySort, settings.recent)
    }
    val pinned = settings.pinned
    val cards = remember(vm, pinned, onOpen, selected) {
        val toggle: (DrawingRef) -> Unit = { ref -> selected = selected?.let { if (ref.uri in it) it - ref.uri else it + ref.uri } }
        val picking = selected != null
        DrawingCards(vm::thumbnail, vm::requestThumbnail, { it.uri in pinned }, if (picking) toggle else onOpen, if (picking) toggle else ({ actionsFor = it }), selected)
    }
    BackHandler(tab != TAB_DRAWINGS || folder != null) { if (tab != TAB_DRAWINGS) tab = TAB_DRAWINGS else folder = null }
    BackHandler(selected != null) { selected = null }

    // Scrolling down gives the drawings the whole screen, if the user wants it so
    val travelLimit = with(LocalDensity.current) { 40.dp.toPx() }
    var hidden by remember { mutableStateOf(false) }
    val watchScroll = remember(travelLimit) {
        object : NestedScrollConnection {
            var travel = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) {
                    travel = if (travel * consumed.y < 0) consumed.y else travel + consumed.y
                    if (travel < -travelLimit) hidden = true else if (travel > travelLimit / 2) hidden = false
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(tab, folder) { hidden = false; watchScroll.travel = 0f }
    val away = hidden && settings.dockAutoHide && selected == null && vm.done == null && (tab == TAB_DRAWINGS || tab == TAB_FOLDERS)
    val pinch = remember(onUpdateSettings) {
        { step: Int -> onUpdateSettings { s -> s.copy(gallerySize = GallerySize.entries[(s.gallerySize.ordinal + step).coerceIn(GallerySize.entries.indices)]) } }
    }
    val swipeLimit = with(LocalDensity.current) { 72.dp.toPx() }

    val typing = tab == TAB_SEARCH && WindowInsets.isImeVisible
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WideLayout
        val holder = rememberSaveableStateHolder()
        AnimatedContent(
            tab,
            Modifier.nestedScroll(watchScroll).pointerInput(selected != null) {
                // A swipe to the side goes to the next place of the bar
                if (selected != null) return@pointerInput
                var total = 0f
                detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = {
                    if (total < -swipeLimit && tab < TAB_SEARCH) tab++ else if (total > swipeLimit && tab > TAB_DRAWINGS) tab--
                }) { change, by -> change.consume(); total += by }
            },
            transitionSpec = {
                val side = if (targetState > initialState) 1 else -1
                (fadeIn(tween(220, 40)) + slideInHorizontally(Motion.move()) { side * it / 14 }) togetherWith fadeOut(tween(90))
            },
            label = "tab",
        ) { shown ->
            holder.SaveableStateProvider(shown) {
                val shared = shown == tab
                when (shown) {
                    TAB_DRAWINGS -> Box(if (settings.galleryView == GalleryView.List) Modifier else Modifier.pinchSteps(pinch)) { DrawingsTab(
                        drawings = sorted, pinned = pinned, cards = cards, folder = folder, view = settings.galleryView, size = settings.gallerySize, wide = wide, shared = shared,
                        loading = vm.loading, empty = vm.drawings.isEmpty(), error = vm.error, hasVault = settings.vaultUri != null,
                        onRefresh = vm::refresh, onConnect = pickVault,
                    ) { Notices(vm.drawings, pickVault, onOpen, onOpenHelp, onUpdateSettings) } }
                    TAB_FOLDERS -> FoldersTab(wide, folders, vm.drawings, cards, onPaper = { paperFor = it }) { folder = it; tab = TAB_DRAWINGS }
                    TAB_STYLE -> StyleTab(wide, onUpdateSettings = { change -> tick(); onUpdateSettings(change) }, onOpenSettings = onOpenSettings)
                    TAB_SEARCH -> SearchTab(vm.drawings, vm.infos, settings.recent, query, { query = it }, tag, { tag = it }, cards, shared, searchFocus)
                }
            }
        }

        // The clock stays readable while the lists pass under it
        val surface = MaterialTheme.colorScheme.surface
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(0f to surface, 0.6f to surface.copy(alpha = 0.92f), 1f to surface.copy(alpha = 0f)))
                .statusBarsPadding().height(10.dp),
        )

        // Everything you tap lives at the bottom, within reach of the thumb
        val room = maxWidth
        AnimatedVisibility(!typing && !away, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = if (typing) fadeOut(tween(80)) else fadeOut() + slideOutVertically(Motion.move()) { it }) {
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                UndoNotice(vm.done, vm::forgetUndo) { tick(); vm.undo(follow) }
                AnimatedVisibility(tab == TAB_DRAWINGS && folder != null && selected == null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
                    Row(
                        Modifier.overDock().shadow(6.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(role = Role.Button) { folder = null }.padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.folder_show_all), style = MaterialTheme.typography.labelLarge)
                        Icon(TintaIcons.Close, null, Modifier.size(16.dp))
                    }
                }
                val allPinned = picked.isNotEmpty() && picked.all { it.uri in pinned }
                if (selected != null) SelectionDock(
                    picked.size, allPinned, onClose = { selected = null },
                    onPin = {
                        val uris = picked.map { it.uri }.toSet()
                        onUpdateSettings { s -> s.copy(pinned = if (allPinned) s.pinned - uris else s.pinned + uris) }
                        selected = null
                    },
                    onShare = { share(picked); selected = null }, onMove = { moving = picked },
                    onDelete = { vm.delete(picked, follow); selected = null },
                ) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tabs = listOf(
                        DockTab(TintaIcons.Drawings, stringResource(R.string.tab_drawings)), DockTab(TintaIcons.Folders, stringResource(R.string.tab_folders)),
                        DockTab(TintaIcons.Style, stringResource(R.string.tab_style)), DockTab(TintaIcons.Search, stringResource(R.string.tab_search)),
                    )
                    val dock = @Composable {
                        NavDock(tabs, tab, showLabels = settings.dockLabels, maxWidth = room - 24.dp - DockHeight - 8.dp, onSelect = { i ->
                            // A second tap on the active place opens its options, like the tools do
                            if (i == tab) when (i) {
                                TAB_DRAWINGS -> showView = true
                                TAB_FOLDERS -> folder = null
                                TAB_STYLE -> onOpenSettings()
                                TAB_SEARCH -> searchFocus++
                            } else { tick(); tab = i; if (i == TAB_SEARCH) searchFocus++ }
                        })
                    }
                    // The main action sits on the side of the hand that holds the phone
                    if (settings.hand == Hand.Right) { dock(); NewButton(onNewDrawing) } else { NewButton(onNewDrawing); dock() }
                }
            }
        }
    }

    if (showView) ModalBottomSheet(onDismissRequest = { showView = false }) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.gallery_view), style = MaterialTheme.typography.titleMedium)
            GalleryViewChoice(settings.galleryView) { v -> onUpdateSettings { it.copy(galleryView = v) } }
            if (settings.galleryView != GalleryView.List) {
                Text(stringResource(R.string.gallery_size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                GallerySizeChoice(settings.gallerySize) { v -> onUpdateSettings { it.copy(gallerySize = v) } }
            }
            Text(stringResource(R.string.gallery_sort), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            for (row in GallerySort.entries.chunked(2)) Segments(row, settings.gallerySort, { stringResource(it.label) }) { v -> onUpdateSettings { it.copy(gallerySort = v) } }
            folder?.let { f -> TextButton(onClick = { showView = false; paperFor = f }) { Text(stringResource(R.string.folder_paper)) } }
        }
    }
    DrawingActions(
        actionsFor, moving, vm, onClose = { actionsFor = null }, onUpdateSettings = onUpdateSettings,
        onSelect = { selected = setOf(it.uri) }, onMove = { moving = it; if (it.isEmpty()) selected = null }, onShare = share, onDelete = { vm.delete(it, follow) },
    )
    paperFor?.let { f -> FolderPaperSheet(f, onDismiss = { paperFor = null }) { own -> tick(); onUpdateSettings { s -> s.copy(folderPapers = if (own == null) s.folderPapers - f else s.folderPapers + (f to own)) } } }
}

private val GallerySort.label get() = when (this) {
    GallerySort.Recent -> R.string.sort_recent
    GallerySort.Opened -> R.string.sort_opened
    GallerySort.Name -> R.string.sort_name
    GallerySort.Oldest -> R.string.sort_oldest
}

@Composable
fun GalleryViewChoice(selected: GalleryView, onSelect: (GalleryView) -> Unit) = Segments(
    GalleryView.entries, selected,
    { stringResource(when (it) { GalleryView.Featured -> R.string.view_featured; GalleryView.Grid -> R.string.view_grid; GalleryView.List -> R.string.view_list }) },
    onSelect = onSelect,
)

@Composable
fun GallerySizeChoice(selected: GallerySize, onSelect: (GallerySize) -> Unit) = Segments(
    GallerySize.entries, selected,
    { stringResource(when (it) { GallerySize.Small -> R.string.size_small; GallerySize.Medium -> R.string.size_medium; GallerySize.Large -> R.string.size_large }) },
    onSelect = onSelect,
)

fun sortDrawings(drawings: List<DrawingRef>, sort: GallerySort, recent: List<String>): List<DrawingRef> = when (sort) {
    GallerySort.Recent -> drawings.sortedByDescending { it.lastModified }
    GallerySort.Opened -> {
        // Opened most recently first; never-opened ones after them, newest first
        val order = recent.withIndex().associate { (i, uri) -> uri to i }
        drawings.sortedWith(compareBy<DrawingRef> { order[it.uri] ?: Int.MAX_VALUE }.thenByDescending { it.lastModified })
    }
    GallerySort.Name -> drawings.sortedBy { it.name.lowercase() }
    GallerySort.Oldest -> drawings.sortedBy { it.lastModified }
}

/** The + button grows into the empty canvas. */
@Composable
private fun NewButton(onClick: () -> Unit) {
    val label = stringResource(R.string.gallery_new_drawing)
    val nav = LocalNavAnimatedContentScope.current
    Box(
        Modifier.size(DockHeight)
            .then(with(nav) { Modifier.animateEnterExit(enter = scaleIn(Motion.rise()) + fadeIn(), exit = scaleOut() + fadeOut()) })
            .sharedDrawing(NEW_DRAWING, corner = DockHeight / 2).shadow(12.dp, CircleShape).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(TintaIcons.Plus, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimary) }
}
