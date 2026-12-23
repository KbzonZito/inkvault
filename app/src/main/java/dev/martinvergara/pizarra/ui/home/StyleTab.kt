package dev.martinvergara.pizarra.ui.home

import dev.martinvergara.pizarra.ui.theme.isCanvasDark
import dev.martinvergara.pizarra.ui.components.NameDialog
import dev.martinvergara.pizarra.settings.GalleryView
import dev.martinvergara.pizarra.settings.plainName
import dev.martinvergara.pizarra.settings.FolderPaper
import dev.martinvergara.pizarra.settings.SavedLook
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.Corners
import dev.martinvergara.pizarra.settings.DockSide
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.Ink
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.settings.Look
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Pattern
import dev.martinvergara.pizarra.settings.ThemeMode
import dev.martinvergara.pizarra.settings.Titles
import dev.martinvergara.pizarra.ui.components.Segments
import dev.martinvergara.pizarra.ui.theme.Hanken
import dev.martinvergara.pizarra.ui.theme.Handwriting
import dev.martinvergara.pizarra.ui.theme.LocalTinta
import dev.martinvergara.pizarra.ui.theme.inkColor
import dev.martinvergara.pizarra.ui.theme.isDark
import dev.martinvergara.pizarra.ui.theme.paperPattern
import dev.martinvergara.pizarra.ui.theme.sheet
import dev.martinvergara.pizarra.ui.theme.supportsDynamicColor

/** How the app looks. Everything applies at once, so the screen itself is the preview. */
@Composable
fun StyleTab(wide: Boolean, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit, onOpenSettings: () -> Unit) {
    val s = LocalAppSettings.current
    val dark = s.isDark()
    val first = @Composable {
        Section(R.string.style_looks) { Looks(s, onUpdateSettings) }
        Section(R.string.style_ink) {
            val inks = Ink.entries.filter { it != Ink.System || supportsDynamicColor }
            for (row in inks.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (ink in row) InkChoice(ink, s.ink == ink, Modifier.weight(1f)) { onUpdateSettings { it.copy(ink = ink) } }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        Section(R.string.style_day_paper) { Papers(Paper.days, s.dayPaper, s.pattern) { p -> onUpdateSettings { it.copy(dayPaper = p) } } }
        Section(R.string.style_night_paper) { Papers(Paper.nights, s.nightPaper, s.pattern) { p -> onUpdateSettings { it.copy(nightPaper = p) } } }
    }
    val second = @Composable {
        Section(R.string.settings_theme) {
            Segments(listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System), s.themeMode, {
                stringResource(when (it) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark })
            }) { v -> onUpdateSettings { it.copy(themeMode = v) } }
        }
        Section(R.string.style_pattern) {
            Patterns(s.pattern, s.paper(dark)) { p -> onUpdateSettings { it.copy(pattern = p) } }
        }
        Section(R.string.style_titles) {
            Segments(Titles.entries, s.titles, { stringResource(if (it == Titles.Clean) R.string.titles_clean else R.string.titles_hand) }) { v -> onUpdateSettings { it.copy(titles = v) } }
        }
        Section(R.string.style_corners) {
            Segments(Corners.entries, s.corners, {
                stringResource(when (it) { Corners.Straight -> R.string.corners_straight; Corners.Soft -> R.string.corners_soft; Corners.Round -> R.string.corners_round })
            }) { v -> onUpdateSettings { it.copy(corners = v) } }
        }
        Section(R.string.style_gallery) {
            GalleryViewChoice(s.galleryView) { v -> onUpdateSettings { it.copy(galleryView = v) } }
            if (s.galleryView != GalleryView.List) GallerySizeChoice(s.gallerySize) { v -> onUpdateSettings { it.copy(gallerySize = v) } }
        }
        Section(R.string.style_bar) {
            Segments(listOf(true, false), s.dockLabels, { stringResource(if (it) R.string.bar_named else R.string.bar_icons) }) { v -> onUpdateSettings { it.copy(dockLabels = v) } }
            Segments(listOf(false, true), s.dockAutoHide, { stringResource(if (it) R.string.bar_hides else R.string.bar_stays) }) { v -> onUpdateSettings { it.copy(dockAutoHide = v) } }
        }
        if (wide) Section(R.string.style_tools) {
            Segments(DockSide.entries, s.dockSide, { stringResource(if (it == DockSide.Bottom) R.string.tools_bottom else R.string.tools_side) }) { v -> onUpdateSettings { it.copy(dockSide = v) } }
        }
        Section(R.string.settings_hand) {
            Segments(listOf(Hand.Left, Hand.Right), s.hand, { stringResource(if (it == Hand.Right) R.string.hand_right else R.string.hand_left) }) { v -> onUpdateSettings { it.copy(hand = v) } }
        }
        OutlinedButton(onOpenSettings, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = LocalTinta.current.control) {
            Icon(Icons.Outlined.Settings, null, Modifier.padding(end = 10.dp).size(20.dp))
            Text(stringResource(R.string.style_all_settings), textAlign = TextAlign.Center)
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = if (wide) 48.dp else 20.dp).padding(top = 28.dp, bottom = DockSpace),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        TabTitle(stringResource(R.string.tab_style))
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) { first() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) { second() }
        } else Column(verticalArrangement = Arrangement.spacedBy(28.dp)) { first(); second() }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        content()
    }
}

val Pattern.label get() = when (this) {
    Pattern.Plain -> R.string.pattern_plain
    Pattern.Dots -> R.string.pattern_dots
    Pattern.Grid -> R.string.pattern_grid
    Pattern.Lines -> R.string.pattern_lines
}

private val Paper.label get() = when (this) {
    Paper.White -> R.string.paper_white
    Paper.Bone -> R.string.paper_bone
    Paper.Mist -> R.string.paper_mist
    Paper.Night -> R.string.paper_night
    Paper.Blueprint -> R.string.paper_blueprint
    Paper.Slate -> R.string.paper_slate
}

private val Ink.label get() = when (this) {
    Ink.Blue -> R.string.ink_blue
    Ink.Black -> R.string.ink_black
    Ink.Green -> R.string.ink_green
    Ink.Crimson -> R.string.ink_crimson
    Ink.Violet -> R.string.ink_violet
    Ink.Copper -> R.string.ink_copper
    Ink.System -> R.string.ink_system
}

@Composable
private fun Looks(s: AppSettings, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val ready = listOf(
        Look.Classic to R.string.look_classic, Look.Notebook to R.string.look_notebook,
        Look.Cyanotype to R.string.look_cyanotype, Look.Chalkboard to R.string.look_chalkboard,
    )
    val mine = s.savedLooks
    var editing by remember { mutableStateOf<SavedLook?>(null) }
    editing?.let { saved ->
        NameDialog(
            stringResource(R.string.look_name), saved.name, onDismiss = { editing = null }, removeLabel = stringResource(R.string.look_remove),
            onRemove = { onUpdateSettings { st -> st.copy(savedLooks = st.savedLooks - saved) } },
        ) { name -> onUpdateSettings { st -> st.copy(savedLooks = st.savedLooks.map { if (it == saved) it.copy(name = plainName(name)) else it }) } }
    }
    val cells: List<@Composable (Modifier) -> Unit> = ready.map { (look, name) ->
        @Composable { mod: Modifier -> LookCard(look, stringResource(name), s.look == look, mod) { onUpdateSettings { it.with(look) } } }
    } + mine.mapIndexed { i, saved ->
        @Composable { mod: Modifier ->
            LookCard(saved.look, saved.name.ifEmpty { stringResource(R.string.look_mine, mine.size - i) }, s.look == saved.look, mod, onHold = { editing = saved }) {
                onUpdateSettings { it.with(saved.look) }
            }
        }
    }
    for (row in cells.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (cell in row) cell(Modifier.weight(1f))
        if (row.size == 1) Box(Modifier.weight(1f))
    }
    val new = mine.none { it.look == s.look } && ready.none { it.first == s.look }
    if (new && mine.size < Look.MAX_SAVED) OutlinedButton(
        { onUpdateSettings { it.copy(savedLooks = listOf(SavedLook(it.look)) + it.savedLooks) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = LocalTinta.current.control,
    ) { Text(stringResource(R.string.look_save), textAlign = TextAlign.Center) }
    if (mine.isNotEmpty()) Text(stringResource(R.string.look_remove_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A small page of the look: its paper, print, corners, letters and ink. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LookCard(look: Look, name: String, selected: Boolean, modifier: Modifier, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val night = when (look.theme) { ThemeMode.Light -> false; ThemeMode.Dark -> true; ThemeMode.System -> LocalAppSettings.current.let { if (it.themeMode == ThemeMode.System) it.isDark() else false } }
    val paper = if (night) look.nightPaper else look.dayPaper
    val ink = inkColor(look.ink, paper)
    val shape = RoundedCornerShape(look.corners.sheet)
    // Half of the card at most, whatever the letter size
    val shrink = LocalDensity.current.fontScale.let { if (it > 1.25f) 1.25f / it else 1f }
    val ring by animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, label = "ring")
    Column(
        modifier.border(2.dp, ring, RoundedCornerShape(look.corners.sheet + 5.dp)).padding(5.dp).clip(shape)
            .background(Color(paper.sheet)).paperPattern(look.pattern, paper, 16.dp).border(1.dp, Color(paper.line), shape)
            .combinedClickable(role = Role.RadioButton, onLongClickLabel = onHold?.let { stringResource(R.string.look_edit) }, onLongClick = onHold, onClick = onClick)
            .semantics { this.selected = selected }.heightIn(min = 104.dp).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            name, color = Color(paper.text), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (look.titles == Titles.Hand) TextStyle(fontFamily = Handwriting, fontSize = 20.sp * shrink) else TextStyle(fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 18.sp * shrink),
        )
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 44.dp, height = 22.dp).background(ink, CircleShape))
            Box(Modifier.size(width = 52.dp, height = 24.dp).drawBehind { scribble(ink) })
        }
    }
}

@Composable
private fun InkChoice(ink: Ink, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color by animateColorAsState(inkColor(ink, LocalTinta.current.paper), label = "ink")
    val ring by animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, label = "ring")
    val gap by animateDpAsState(if (selected) 5.dp else 2.dp, label = "gap")
    Column(
        modifier.clip(LocalTinta.current.control).clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp).border(2.dp, ring, CircleShape).padding(gap).background(color, CircleShape))
        Text(stringResource(ink.label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Patterns(selected: Pattern, paper: Paper, onSelect: (Pattern) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (p in Pattern.entries) Swatch(p == selected, stringResource(p.label), Modifier.weight(1f), { onSelect(p) }) {
            Box(Modifier.fillMaxWidth().height(58.dp).background(Color(paper.sheet)).paperPattern(p, paper, 13.dp))
        }
    }
}

/** A paper for the drawings of one folder only, or none ([onChange] with null). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPaperSheet(folder: String, onDismiss: () -> Unit, onChange: (FolderPaper?) -> Unit) {
    val s = LocalAppSettings.current
    val own = s.folderPapers[folder]
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.folder_paper_title, folderLabel(folder)), style = MaterialTheme.typography.titleLarge)
            Segments(listOf(false, true), own != null, { stringResource(if (it) R.string.folder_paper_own else R.string.folder_paper_same) }) { on ->
                onChange(if (on) FolderPaper(s.dayPaper, s.nightPaper, s.pattern) else null)
            }
            if (own != null) {
                Section(R.string.style_day_paper) { Papers(Paper.days, own.day, own.pattern) { onChange(own.copy(day = it)) } }
                Section(R.string.style_night_paper) { Papers(Paper.nights, own.night, own.pattern) { onChange(own.copy(night = it)) } }
                Section(R.string.style_pattern) { Patterns(own.pattern, s.paper(s.isCanvasDark(), folder)) { onChange(own.copy(pattern = it)) } }
            }
            Text(stringResource(R.string.folder_paper_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Papers(papers: List<Paper>, selected: Paper, pattern: Pattern, onSelect: (Paper) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (paper in papers) {
            val ink = inkColor(LocalAppSettings.current.ink, paper)
            Swatch(paper == selected, stringResource(paper.label), Modifier.weight(1f), { onSelect(paper) }) {
                Box(Modifier.fillMaxWidth().height(76.dp).background(Color(paper.sheet)).paperPattern(pattern, paper, 13.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 56.dp, height = 26.dp).drawBehind { scribble(ink) })
                }
            }
        }
    }
}

@Composable
private fun Swatch(selected: Boolean, label: String, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = LocalTinta.current.sheet
    val ring by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "ring")
    Column(
        modifier.clip(shape).clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected; contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.clip(shape).border(if (selected) 2.dp else 1.dp, ring, shape)) { content() }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 2.dp))
    }
}

private fun DrawScope.scribble(color: Color) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(0.04f * w, 0.7f * h)
        cubicTo(0.16f * w, 0.0f, 0.34f * w, 0.0f, 0.36f * w, 0.4f * h)
        cubicTo(0.38f * w, 0.8f * h, 0.24f * w, 0.95f * h, 0.38f * w, 0.8f * h)
        cubicTo(0.52f * w, 0.62f * h, 0.58f * w, 0.05f * h, 0.68f * w, 0.24f * h)
        cubicTo(0.76f * w, 0.42f * h, 0.62f * w, 0.84f * h, 0.76f * w, 0.74f * h)
        quadraticTo(0.86f * w, 0.62f * h, 0.96f * w, 0.42f * h)
    }
    drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}
