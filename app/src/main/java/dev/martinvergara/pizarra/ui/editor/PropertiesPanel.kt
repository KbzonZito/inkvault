package dev.martinvergara.pizarra.ui.editor

import dev.martinvergara.pizarra.ui.dock.penSetNames
import dev.martinvergara.pizarra.ui.components.NameDialog
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.PenSet
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.height
import dev.martinvergara.pizarra.ui.dock.label
import dev.martinvergara.pizarra.ui.dock.icon
import dev.martinvergara.pizarra.ui.theme.TintaIcons
import dev.martinvergara.pizarra.ui.theme.LocalTinta
import dev.martinvergara.pizarra.render.SceneRenderer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.editor.EditorState
import dev.martinvergara.pizarra.editor.LinearKind
import dev.martinvergara.pizarra.editor.PenKind
import dev.martinvergara.pizarra.editor.ShapeKind
import dev.martinvergara.pizarra.editor.SelectMode
import dev.martinvergara.pizarra.editor.Style
import dev.martinvergara.pizarra.editor.Tool
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.settings.PenPreset
import dev.martinvergara.pizarra.scene.FontFamily as XFont

/**
 * Options for the current tool, or for the selection. Rows of large chips, so a thumb can pick
 * them without precision; sections appear only when they apply.
 */
@Composable
fun PropertiesPanel(
    state: EditorState,
    onClose: () -> Unit,
    redraw: () -> Unit,
    renderer: SceneRenderer,
    presets: List<PenPreset> = emptyList(),
    onPen: (Int) -> Unit = {},
    /** The new list and which pen is in the hand. */
    onPresetsChange: (List<PenPreset>, Int) -> Unit = { _, _ -> },
    recentColors: List<String> = emptyList(),
    onCustomColor: (String) -> Unit = {},
    sets: List<PenSet> = emptyList(),
    set: Int = 0,
    onSet: (Int) -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit = {},
) {
    var picking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }

    val selected = state.selectedElements
    val types = if (selected.isNotEmpty()) selected.map { it.type }.toSet() else when (state.tool) {
        Tool.Pen -> setOf(ElementType.FREEDRAW)
        Tool.Shapes -> setOf(state.shapeKind.type)
        Tool.Arrow -> setOf(state.linearKind.type)
        Tool.Text -> setOf(ElementType.TEXT)
        else -> emptySet()
    }
    // Swatches show the color as it will look on this paper
    val shownColor: (String) -> Int = { if (state.tool == Tool.Pen) renderer.penColor(it, state.activeStyle.opacity) else renderer.strokeColor(it) }
    val style = state.activeStyle
    val update: ((Style) -> Style) -> Unit = { state.updateStyle(it); redraw() }
    val hasShape = types.any { it in ElementType.shapes }
    val hasLinear = types.any { it == ElementType.LINE || it == ElementType.ARROW }
    val hasArrow = ElementType.ARROW in types
    val hasText = ElementType.TEXT in types || selected.any { e -> e.boundElements.orEmpty().any { it.type == "text" } }
    val hasFreedraw = ElementType.FREEDRAW in types
    val highlighter = selected.isEmpty() && state.tool == Tool.Pen && state.penKind == PenKind.Highlighter

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 14.dp,
        modifier = Modifier.widthIn(max = 520.dp),
    ) {
        Column(
            Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selected.isEmpty() && state.tool == Tool.Eraser) {
                Section(R.string.props_eraser) {
                    Chip(stringResource(R.string.eraser_partial), state.eraserPartial && !state.eraserLasso) { state.eraserPartial = true; state.eraserLasso = false }
                    Chip(stringResource(R.string.eraser_whole), !state.eraserPartial && !state.eraserLasso) { state.eraserPartial = false; state.eraserLasso = false }
                    Chip(stringResource(R.string.eraser_lasso), state.eraserLasso) { state.eraserLasso = true }
                }
                return@Column
            }
            if (selected.isEmpty() && state.tool == Tool.Select) {
                Section(R.string.props_select) {
                    Chip(stringResource(R.string.select_enclose), state.selectMode == SelectMode.Enclose) { state.selectMode = SelectMode.Enclose }
                    Chip(stringResource(R.string.select_touch), state.selectMode == SelectMode.Touch) { state.selectMode = SelectMode.Touch }
                    Chip(stringResource(R.string.select_brush), state.selectMode == SelectMode.Brush) { state.selectMode = SelectMode.Brush }
                }
                Text(stringResource(R.string.select_finger_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            if (types.isEmpty()) {
                Text(stringResource(R.string.props_nothing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            // Kind of tool
            if (selected.isEmpty()) when (state.tool) {
                Tool.Pen -> StrokeSample(Color(renderer.penColor(style.strokeColor, style.opacity)), style.strokeWidth, renderer.penOpacity(style.opacity) * 100)
                Tool.Shapes, Tool.Arrow -> Section(R.string.props_kind) {
                    listOf(ShapeKind.Rectangle to R.string.shape_rectangle, ShapeKind.Ellipse to R.string.shape_ellipse, ShapeKind.Diamond to R.string.shape_diamond).forEach { (k, l) ->
                        IconChip(k.icon, stringResource(l), state.tool == Tool.Shapes && state.shapeKind == k) { state.tool = Tool.Shapes; state.shapeKind = k }
                    }
                    listOf(LinearKind.Arrow to R.string.linear_arrow, LinearKind.Line to R.string.linear_line).forEach { (k, l) ->
                        IconChip(k.icon, stringResource(l), state.tool == Tool.Arrow && state.linearKind == k) { state.tool = Tool.Arrow; state.linearKind = k }
                    }
                }
                else -> {}
            }

            ColorSection(R.string.props_stroke) {
                val palette = if (highlighter) Style.highlighterColors else Style.strokeColors
                palette.forEach { c -> Swatch(c, shownColor, style.strokeColor.equals(c, true)) { update { s -> s.copy(strokeColor = c) } } }
                // Colors picked freely before, and the current one if it's not in the palette
                (listOf(style.strokeColor) + recentColors).distinctBy { it.lowercase() }
                    .filter { c -> c != "transparent" && palette.none { it.equals(c, true) } }.take(6)
                    .forEach { c -> Swatch(c, shownColor, style.strokeColor.equals(c, true)) { update { s -> s.copy(strokeColor = c) } } }
                CustomSwatch { picking = "stroke" }
            }
            if (hasShape || hasFreedraw && selected.isNotEmpty()) {
                ColorSection(R.string.props_background) {
                    Style.backgroundColors.forEach { c -> Swatch(c, renderer::color, style.backgroundColor.equals(c, true)) { update { s -> s.copy(backgroundColor = c) } } }
                    (listOf(style.backgroundColor) + recentColors).distinctBy { it.lowercase() }
                        .filter { c -> c != "transparent" && Style.backgroundColors.none { it.equals(c, true) } }.take(6)
                        .forEach { c -> Swatch(c, renderer::color, style.backgroundColor.equals(c, true)) { update { s -> s.copy(backgroundColor = c) } } }
                    CustomSwatch { picking = "background" }
                }
            }
            if (hasShape && style.backgroundColor != "transparent") {
                Section(R.string.props_fill) {
                    listOf("hachure" to R.string.fill_hachure, "cross-hatch" to R.string.fill_cross, "zigzag" to R.string.fill_zigzag, "solid" to R.string.fill_solid).forEach { (v, l) ->
                        Chip(stringResource(l), style.fillStyle == v) { update { s -> s.copy(fillStyle = v) } }
                    }
                }
            }
            if (hasShape || hasLinear || hasFreedraw) {
                Section(R.string.props_width) {
                    val widths = if (hasFreedraw && !hasShape && !hasLinear) PenPreset.widths else listOf(1.0, 2.0, 4.0)
                    widths.forEach { w -> WidthChip(w, style.strokeWidth == w) { update { s -> s.copy(strokeWidth = w) } } }
                }
            }
            if (selected.isEmpty() && state.tool == Tool.Pen) {
                Section(R.string.props_kind) {
                    for (kind in PenKind.entries) Chip(stringResource(kind.label), state.penKind == kind) { state.changePenKind(kind); redraw() }
                }
                Section(R.string.props_line) {
                    Chip(stringResource(R.string.line_free), !state.ruler) { state.ruler = false }
                    Chip(stringResource(R.string.line_straight), state.ruler) { state.ruler = true }
                }
                if (sets.isNotEmpty()) {
                    val names = penSetNames(sets)
                    var editing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(-1) }
                    Section(R.string.pen_sets) {
                        names.forEachIndexed { i, name ->
                            // A second tap on the one in use changes its name, like the tools open their options
                            Chip(name, i == set) { if (i == set) editing = i else onSet(i) }
                        }
                        if (sets.size < PenSet.MAX) {
                            val add = stringResource(R.string.pen_set_add)
                            ChipBox(false, onClick = { onUpdateSettings { it.addPenSet() } }) { androidx.compose.material3.Icon(TintaIcons.Plus, add, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    if (editing in sets.indices) {
                        val i = editing
                        NameDialog(
                            stringResource(R.string.pen_set_name), names[i], onDismiss = { editing = -1 }, removeLabel = stringResource(R.string.pen_set_remove),
                            onRemove = if (sets.size < 2) null else ({ val next = if (i == 0) 1 else 0; onSet(next); onUpdateSettings { it.removePenSet(i) } }),
                        ) { name -> if (name != names[i]) onUpdateSettings { it.renamePenSet(i, name) } }
                    }
                }
                Section(R.string.props_favorites) {
                    presets.forEachIndexed { i, preset ->
                        PresetChip(preset, Color(renderer.penColor(preset.color, if (preset.kind == PenKind.Highlighter) 40.0 else 100.0)), i == state.penIndex, onClick = { onPen(i) }) {
                            if (presets.size > 1) onPresetsChange(presets.filterIndexed { j, _ -> j != i }, if (state.penIndex > i) state.penIndex - 1 else state.penIndex)
                        }
                    }
                    if (presets.size < PenPreset.MAX) {
                        val add = stringResource(R.string.pen_add)
                        // A copy of the one in use, ready to be changed
                        ChipBox(false, onClick = { presets.getOrNull(state.penIndex)?.let { onPresetsChange(presets + it, presets.size) } }) {
                            androidx.compose.material3.Icon(TintaIcons.Plus, add, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (hasShape || hasLinear) {
                Section(R.string.props_stroke_style) {
                    listOf("solid", "dashed", "dotted").forEach { v -> LineChip(v, style.strokeStyle == v) { update { s -> s.copy(strokeStyle = v) } } }
                }
                Section(R.string.props_sloppiness) {
                    listOf(0.0 to R.string.sloppy_architect, 1.0 to R.string.sloppy_artist, 2.0 to R.string.sloppy_cartoonist).forEach { (v, l) ->
                        Chip(stringResource(l), style.roughness == v) { update { s -> s.copy(roughness = v) } }
                    }
                }
                if (types.any { it == ElementType.RECTANGLE || it == ElementType.DIAMOND || it == ElementType.LINE }) {
                    Section(R.string.props_edges) {
                        Chip(stringResource(R.string.edges_sharp), !style.rounded) { update { s -> s.copy(rounded = false) } }
                        Chip(stringResource(R.string.edges_round), style.rounded) { update { s -> s.copy(rounded = true) } }
                    }
                }
            }
            if (hasArrow) {
                Section(R.string.props_arrow_type) {
                    Chip(stringResource(R.string.arrow_type_straight), !style.elbow && !style.rounded) { update { s -> s.copy(elbow = false, rounded = false) } }
                    Chip(stringResource(R.string.arrow_type_curved), !style.elbow && style.rounded) { update { s -> s.copy(elbow = false, rounded = true) } }
                    Chip(stringResource(R.string.arrow_type_elbow), style.elbow) { update { s -> s.copy(elbow = true) } }
                }
                Section(R.string.props_arrow_start) {
                    arrowheads.forEach { (v, l) -> Chip(stringResource(l), style.startArrowhead == v) { update { s -> s.copy(startArrowhead = v) } } }
                }
                Section(R.string.props_arrow_end) {
                    arrowheads.forEach { (v, l) -> Chip(stringResource(l), style.endArrowhead == v) { update { s -> s.copy(endArrowhead = v) } } }
                }
            }
            if (hasText) {
                Section(R.string.props_font) {
                    listOf(XFont.EXCALIFONT to R.string.font_hand, XFont.VIRGIL to R.string.font_virgil, XFont.HELVETICA to R.string.font_normal, XFont.CASCADIA to R.string.font_code).forEach { (v, l) ->
                        Chip(stringResource(l), style.fontFamily == v) { update { s -> s.copy(fontFamily = v) } }
                    }
                }
                Section(R.string.props_font_size) {
                    listOf(16.0 to "S", 20.0 to "M", 28.0 to "L", 36.0 to "XL").forEach { (v, l) -> Chip(l, style.fontSize == v) { update { s -> s.copy(fontSize = v) } } }
                }
                if (selected.isEmpty() || selected.any { it.isText && it.containerId == null }) {
                    Section(R.string.props_align) {
                        listOf("left" to R.string.align_left, "center" to R.string.align_center, "right" to R.string.align_right).forEach { (v, l) ->
                            Chip(stringResource(l), style.textAlign == v) { update { s -> s.copy(textAlign = v) } }
                        }
                    }
                }
            }
            Column {
                Text(stringResource(R.string.props_opacity, style.opacity.toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = style.opacity.toFloat(),
                    onValueChange = { v -> update { s -> s.copy(opacity = (v / 10).toInt() * 10.0) } },
                    valueRange = 10f..100f,
                    steps = 8,
                )
            }
        }
    }
    picking?.let { target ->
        val style = state.activeStyle
        dev.martinvergara.pizarra.ui.components.ColorPickerDialog(
            initial = if (target == "stroke") style.strokeColor else style.backgroundColor,
            onDismiss = { picking = null },
        ) { c ->
            onCustomColor(c)
            state.updateStyle { s -> if (target == "stroke") s.copy(strokeColor = c) else s.copy(backgroundColor = c) }
            redraw()
        }
    }
}

/** What the pen draws right now, on the bar's own color. */
@Composable
private fun StrokeSample(color: Color, width: Double, opacity: Double) {
    val shown by animateColorAsState(color, label = "sample")
    val w by animateDpAsState((width * 4.25).coerceIn(1.5, 26.0).dp, label = "sample width")
    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.05f, size.height * 0.68f)
            cubicTo(size.width * 0.18f, -size.height * 0.1f, size.width * 0.26f, size.height * 0.1f, size.width * 0.3f, size.height * 0.5f)
            cubicTo(size.width * 0.36f, size.height * 1.1f, size.width * 0.44f, size.height * 0.1f, size.width * 0.54f, size.height * 0.34f)
            cubicTo(size.width * 0.62f, size.height * 0.56f, size.width * 0.62f, size.height * 0.92f, size.width * 0.74f, size.height * 0.6f)
            quadraticTo(size.width * 0.84f, size.height * 0.3f, size.width * 0.95f, size.height * 0.5f)
        }
        drawPath(path, shown.copy(alpha = (opacity / 100).toFloat()), style = Stroke(w.toPx(), cap = StrokeCap.Round))
    }
}

/** A saved pen: a stroke in its color and width. Tap to use, long-press to remove. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PresetChip(preset: PenPreset, color: Color, selected: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    val shape = LocalTinta.current.control
    val name = stringResource(R.string.pen_named, stringResource(preset.kind.label), colorName(preset.color))
    Box(
        Modifier.clip(shape).border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .combinedClickable(onClick = onClick, onLongClick = onRemove, onLongClickLabel = stringResource(R.string.props_favorite_remove), role = Role.RadioButton)
            .semantics { contentDescription = name },
    ) {
        Canvas(Modifier.padding(horizontal = 12.dp, vertical = 14.dp).size(width = 34.dp, height = 18.dp)) {
            val w = if (preset.kind == PenKind.Highlighter) size.height * 0.9f else (1.5f + preset.width.toFloat() * 2.2f).dp.toPx().coerceAtMost(size.height * 0.6f)
            val path = androidx.compose.ui.graphics.Path().apply {
                if (preset.kind == PenKind.Highlighter) {
                    moveTo(w / 2, size.height / 2); lineTo(size.width - w / 2, size.height / 2)
                } else {
                    moveTo(w / 2, size.height * 0.7f)
                    cubicTo(size.width * 0.3f, -size.height * 0.1f, size.width * 0.6f, size.height * 1.1f, size.width - w / 2, size.height * 0.3f)
                }
            }
            drawPath(path, color.copy(alpha = if (preset.kind == PenKind.Highlighter) 0.45f else 1f), style = Stroke(width = w, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun IconChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "chip")
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(bg).selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { androidx.compose.material3.Icon(icon, label, Modifier.size(24.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
}

/** Spoken names for the palette, so TalkBack does not read hex codes. */
private val colorNames = mapOf(
    "transparent" to R.string.color_none,
    "#1e1e1e" to R.string.color_black, "#e03131" to R.string.color_red, "#2f9e44" to R.string.color_green,
    "#1971c2" to R.string.color_blue, "#f08c00" to R.string.color_orange, "#9c36b5" to R.string.color_purple,
    "#0c8599" to R.string.color_teal, "#846358" to R.string.color_brown,
    "#ffc9c9" to R.string.color_light_red, "#b2f2bb" to R.string.color_light_green, "#a5d8ff" to R.string.color_light_blue,
    "#ffec99" to R.string.color_light_yellow, "#eebefa" to R.string.color_light_purple, "#99e9f2" to R.string.color_light_teal,
    "#e9ecef" to R.string.color_light_gray, "#fab005" to R.string.color_yellow,
)

@Composable
fun colorName(css: String) = colorNames[css.lowercase()]?.let { stringResource(it) } ?: css

private val arrowheads = listOf(
    null to R.string.arrowhead_none,
    "arrow" to R.string.arrowhead_arrow,
    "triangle" to R.string.arrowhead_triangle,
    "dot" to R.string.arrowhead_dot,
    "bar" to R.string.arrowhead_bar,
)

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Wraps onto more lines instead of running past the panel's edge on narrow screens
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

/** Colors in one row that slides, so the panel covers less of the drawing. */
@Composable
private fun ColorSection(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val scroll = rememberScrollState()
        Row(
            Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                // Fades where there are more
                val w = 28.dp.toPx()
                if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height), blendMode = BlendMode.DstIn)
                if (scroll.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, w), Offset.Zero, Size(w, size.height), blendMode = BlendMode.DstIn)
            }.horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val fg by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "chip text")
    ChipBox(selected, onClick) { Text(label, style = MaterialTheme.typography.labelLarge, color = fg) }
}

@Composable
private fun CustomSwatch(onClick: () -> Unit) {
    val label = stringResource(R.string.color_custom)
    dev.martinvergara.pizarra.ui.components.RainbowSwatch(
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    )
}

@Composable
private fun Swatch(css: String, shownColor: (String) -> Int, selected: Boolean, onClick: () -> Unit) {
    // The selected color shows a ring inside its circle, so nothing grows past the row
    val ring by animateDpAsState(if (selected) 3.dp else 1.dp, label = "swatch")
    val transparent = css == "transparent"
    val color = Color(shownColor(css))
    val colorName = colorName(css)
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(ring, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .padding(if (selected) 5.dp else 0.dp)
            .clip(CircleShape)
            .background(if (transparent) MaterialTheme.colorScheme.surface else color)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = colorName },
        contentAlignment = Alignment.Center,
    ) {
        if (transparent) {
            val line = MaterialTheme.colorScheme.error
            Canvas(Modifier.size(20.dp)) { drawLine(line, Offset(0f, size.height), Offset(size.width, 0f), 2.dp.toPx(), StrokeCap.Round) }
        }
    }
}

@Composable
private fun WidthChip(width: Double, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    ChipBox(selected, onClick) {
        Canvas(Modifier.size(width = 28.dp, height = 20.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), (width * 1.6).dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun LineChip(style: String, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    ChipBox(selected, onClick) {
        Canvas(Modifier.size(width = 32.dp, height = 20.dp)) {
            val effect = when (style) {
                "dashed" -> PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))
                "dotted" -> PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 5.dp.toPx()))
                else -> null
            }
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.5.dp.toPx(), StrokeCap.Round, effect)
        }
    }
}

@Composable
private fun ChipBox(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = LocalTinta.current.control
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0f), label = "chip")
    Box(
        Modifier.heightIn(min = 44.dp).clip(shape).background(bg).border(1.dp, if (selected) bg else MaterialTheme.colorScheme.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}
