package dev.martinvergara.pizarra.ui.home

import dev.martinvergara.pizarra.excalidraw.DrawingInfo
import dev.martinvergara.pizarra.settings.GallerySize
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.GalleryView
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.ui.theme.LocalTinta
import dev.martinvergara.pizarra.ui.theme.TintaIcons

@Composable
fun TabTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.displayMedium, modifier = modifier.semantics { heading() })
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(top = 8.dp).semantics { heading() })
}

private fun LazyGridScope.line(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** The drawings of the vault, or of one folder: one large and the rest, all alike, or as a list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingsTab(
    drawings: List<DrawingRef>, pinned: Set<String>, cards: DrawingCards, folder: String?, view: GalleryView, size: GallerySize, wide: Boolean, shared: Boolean,
    loading: Boolean, empty: Boolean, error: String?, hasVault: Boolean,
    onRefresh: () -> Unit, onConnect: () -> Unit, notices: @Composable () -> Unit,
) {
    val top = drawings.filter { it.uri in pinned }
    val rest = drawings.filter { it.uri !in pinned }
    val margin = if (wide) 48.dp else 20.dp
    PullToRefreshBox(isRefreshing = loading && !empty, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = if (view == GalleryView.List) GridCells.Adaptive(320.dp) else GridCells.Adaptive((if (wide) 210.dp else 150.dp) * size.factor),
            contentPadding = PaddingValues(start = margin, end = margin, bottom = DockSpace),
            horizontalArrangement = Arrangement.spacedBy(if (view == GalleryView.List) 32.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (view == GalleryView.List) 4.dp else 20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            line("title") {
                Column(Modifier.statusBarsPadding().padding(top = 28.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TabTitle(if (folder == null) stringResource(R.string.tab_drawings) else folderLabel(folder))
                    if (folder == null) notices()
                }
            }
            if (!loading && empty) {
                line("empty") { EmptyState(hasVault, error, onConnect) }
            } else if (!loading && drawings.isEmpty()) {
                line("nothing") {
                    Text(
                        stringResource(R.string.gallery_nothing_here), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    )
                }
            }
            val all = top + rest
            var skip = 0
            if (view == GalleryView.Featured && all.isNotEmpty()) {
                val hero = all.first()
                if (wide && all.size > 1) {
                    // The large one on the left, the next six next to it
                    val side = all.subList(1, minOf(all.size, 7))
                    skip = 1 + side.size
                    line("featured") {
                        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            DrawingCard(hero, cards, Modifier.weight(1f), large = true, shared = shared)
                            Column(Modifier.weight(1.35f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                for (row in side.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    for (ref in row) DrawingCard(ref, cards, Modifier.weight(1f), shared = shared)
                                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                } else {
                    skip = 1
                    line("featured") { DrawingCard(hero, cards, Modifier.widthIn(max = 560.dp), large = true, shared = shared) }
                }
            }
            val card: @Composable (DrawingRef, Modifier) -> Unit = { ref, mod ->
                if (view == GalleryView.List) DrawingRow(ref, cards, mod, shared) else DrawingCard(ref, cards, mod, shared = shared)
            }
            val pins = top.drop(skip)
            val others = rest.drop((skip - top.size).coerceAtLeast(0))
            if (pins.isNotEmpty()) {
                line("h-pinned") { SectionLabel(stringResource(R.string.gallery_pinned)) }
                items(pins, key = { it.uri }) { card(it, Modifier.animateItem()) }
                if (others.isNotEmpty()) line("h-all") { SectionLabel(stringResource(R.string.gallery_all)) }
            }
            items(others, key = { it.uri }) { card(it, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun EmptyState(hasVault: Boolean, error: String?, onConnect: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Squiggle(Modifier.padding(bottom = 14.dp).size(width = 160.dp, height = 64.dp))
            Text(stringResource(R.string.gallery_empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                error ?: stringResource(if (hasVault) R.string.gallery_empty_vault else R.string.gallery_empty_body),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            if (!hasVault) Button(onClick = onConnect, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.gallery_connect_vault)) }
        }
    }
}

/** Folders as small stacks of sheets. */
@Composable
fun FoldersTab(wide: Boolean, folders: List<String>, drawings: List<DrawingRef>, cards: DrawingCards, onPaper: (String) -> Unit, onOpen: (String) -> Unit) {
    val byFolder = remember(drawings) { drawings.sortedByDescending { it.lastModified }.groupBy { it.folder } }
    val look = LocalTinta.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (wide) 210.dp else 150.dp), contentPadding = PaddingValues(start = if (wide) 48.dp else 20.dp, end = if (wide) 48.dp else 20.dp, bottom = DockSpace),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxSize(),
    ) {
        line("title") { TabTitle(stringResource(R.string.tab_folders), Modifier.statusBarsPadding().padding(top = 28.dp)) }
        if (folders.isEmpty()) line("nothing") {
            Text(stringResource(R.string.folders_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(folders, key = { it }) { folder ->
            val inside = byFolder[folder].orEmpty()
            Column(Modifier.animateItem().clip(look.sheet).combinedClickable(onLongClickLabel = stringResource(R.string.folder_paper), onLongClick = { onPaper(folder) }) { onOpen(folder) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    val sheet = MaterialTheme.colorScheme.surfaceContainer
                    val line = MaterialTheme.colorScheme.outlineVariant
                    // Only as many sheets as there are drawings
                    for (i in 2 downTo 1) if (inside.size > i) Box(
                        Modifier.offset(y = (-5 * i).dp).padding(horizontal = (6 * i).dp).fillMaxWidth().aspectRatio(4f / 3f).clip(look.sheet).background(sheet).border(1.dp, line, look.sheet),
                    )
                    inside.firstOrNull()?.let { Sheet(it, cards, Modifier.fillMaxWidth().aspectRatio(4f / 3f), shared = false) }
                }
                Column(Modifier.padding(horizontal = 2.dp)) {
                    Text(folderLabel(folder), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    val count = pluralStringResource(R.plurals.drawing_count, inside.size, inside.size)
                    val parent = folder.substringBeforeLast('/', "").substringAfterLast('/')
                    Text(
                        if (parent.isEmpty()) count else stringResource(R.string.folder_inside, count, parent),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    )
                }
            }
        }
    }
}

/** The field sits right over the bar (or the keyboard) and the results grow up from it. */
@Composable
fun SearchTab(
    drawings: List<DrawingRef>, infos: Map<String, DrawingInfo>, recent: List<String>, query: String, onQuery: (String) -> Unit,
    tag: String?, onTag: (String?) -> Unit, cards: DrawingCards, shared: Boolean, focusRequests: Int,
) {
    val clean = query.trim()
    val tags = remember(drawings, infos) { tagCounts(drawings, infos) }
    val found = remember(drawings, infos, recent, clean, tag) {
        if (clean.isEmpty() && tag == null) recent.mapNotNull { uri -> drawings.firstOrNull { it.uri == uri } }.take(8).map { Hit(it) }
        else searchDrawings(drawings, infos, clean, tag)
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val handled = rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(focusRequests) {
        // Coming back from a drawing should not bring the keyboard up again
        if (focusRequests > handled.intValue) { focus.requestFocus(); keyboard?.show() }
        handled.intValue = focusRequests
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 20.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().statusBarsPadding(), reverseLayout = true, contentPadding = PaddingValues(vertical = 12.dp)) {
                items(found, key = { it.ref.uri }) { DrawingRow(it.ref, cards, Modifier.animateItem(), shared, it.snippet) }
                if (found.isEmpty()) item {
                    Text(
                        stringResource(if (clean.isEmpty() && tag == null) R.string.search_hint else R.string.search_nothing), style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else if (clean.isEmpty() && tag == null) item { SectionLabel(stringResource(R.string.sort_opened), Modifier.padding(bottom = 4.dp)) }
            }
            if (tags.isNotEmpty()) LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                // The one in use stays at hand even if it is far down the list
                items(tags.sortedByDescending { it.first.equals(tag, true) }, key = { it.first.lowercase() }) { (name, count) ->
                    FilterChip(
                        selected = name.equals(tag, true), onClick = { onTag(if (name.equals(tag, true)) null else name) }, label = { Text("#$name  $count") },
                        shape = LocalTinta.current.control, modifier = Modifier.animateItem(),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary),
                    )
                }
            }
            val ink = MaterialTheme.colorScheme.primary
            TextField(
                query, onQuery, Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focus), singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                placeholder = { Text(stringResource(R.string.gallery_search), style = MaterialTheme.typography.titleLarge) },
                leadingIcon = { Icon(TintaIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { onQuery("") }) { Icon(TintaIcons.Close, stringResource(R.string.search_clear)) } }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = ink, unfocusedIndicatorColor = ink,
                ),
            )
            Box(Modifier.padding(bottom = if (imeVisible()) 8.dp else 92.dp))
        }
    }
}

@Composable
private fun imeVisible() = WindowInsets.ime.getBottom(LocalDensity.current) > 0
