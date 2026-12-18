package dev.martinvergara.pizarra.ui.editor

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
import dev.martinvergara.pizarra.render.Colors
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
    presets: List<PenPreset> = emptyList(),
    onPresetsChange: (List<PenPreset>) -> Unit = {},
    recentColors: List<String> = emptyList(),
    onCustomColor: (String) -> Unit = {},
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
    val style = state.activeStyle
    val update: ((Style) -> Style) -> Unit = { state.updateStyle(it); redraw() }
    val hasShape = types.any { it in ElementType.shapes }
    val hasLinear = types.any { it == ElementType.LINE || it == ElementType.ARROW }
    val hasArrow = ElementType.ARROW in types
    val hasText = ElementType.TEXT in types || selected.any { e -> e.boundElements.orEmpty().any { it.type == "text" } }
    val hasFreedraw = ElementType.FREEDRAW in types
    val highlighter = selected.isEmpty() && state.tool == Tool.Pen && state.penKind == PenKind.Highlighter

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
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
                Tool.Pen -> {
                    Section(R.string.props_favorites) {
                        val current = PenPreset(state.penKind == PenKind.Highlighter, style.strokeColor, style.strokeWidth)
                        presets.forEachIndexed { i, preset ->
                            PresetChip(
                                preset,
                                selected = preset.highlighter == current.highlighter && preset.color.equals(current.color, true) && preset.width == current.width,
                                onClick = {
                                    state.penKind = if (preset.highlighter) PenKind.Highlighter else PenKind.Pen
                                    state.updateStyle { s -> s.copy(strokeColor = preset.color, strokeWidth = preset.width) }
                                    redraw()
                                },
                                onRemove = { onPresetsChange(presets.filterIndexed { j, _ -> j != i }) },
                            )
                        }
                        if (presets.none { it == current } && presets.size < 8) {
                            ChipBox(false, onClick = { onPresetsChange(presets + current) }) {
                                Text("+", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics { contentDescription = "add" }.widthIn(min = 18.dp))
                            }
                        }
                    }
                    Section(R.string.props_kind) {
                        Chip(stringResource(R.string.pen_pen), state.penKind == PenKind.Pen) { state.penKind = PenKind.Pen }
                        Chip(stringResource(R.string.pen_highlighter), state.penKind == PenKind.Highlighter) { state.penKind = PenKind.Highlighter }
                    }
                }
                Tool.Shapes -> Section(R.string.props_kind) {
                    Chip(stringResource(R.string.shape_rectangle), state.shapeKind == ShapeKind.Rectangle) { state.shapeKind = ShapeKind.Rectangle }
                    Chip(stringResource(R.string.shape_ellipse), state.shapeKind == ShapeKind.Ellipse) { state.shapeKind = ShapeKind.Ellipse }
                    Chip(stringResource(R.string.shape_diamond), state.shapeKind == ShapeKind.Diamond) { state.shapeKind = ShapeKind.Diamond }
                }
                Tool.Arrow -> Section(R.string.props_kind) {
                    Chip(stringResource(R.string.linear_arrow), state.linearKind == LinearKind.Arrow) { state.linearKind = LinearKind.Arrow }
                    Chip(stringResource(R.string.linear_line), state.linearKind == LinearKind.Line) { state.linearKind = LinearKind.Line }
                }
                else -> {}
            }

            Section(R.string.props_stroke) {
                val palette = if (highlighter) Style.highlighterColors else Style.strokeColors
                palette.forEach { c -> Swatch(c, style.strokeColor.equals(c, true)) { update { s -> s.copy(strokeColor = c) } } }
                // Colors picked freely before, and the current one if it's not in the palette
                (listOf(style.strokeColor) + recentColors).distinctBy { it.lowercase() }
                    .filter { c -> c != "transparent" && palette.none { it.equals(c, true) } }.take(6)
                    .forEach { c -> Swatch(c, style.strokeColor.equals(c, true)) { update { s -> s.copy(strokeColor = c) } } }
                CustomSwatch { picking = "stroke" }
            }
            if (hasShape || hasFreedraw && selected.isNotEmpty()) {
                Section(R.string.props_background) {
                    Style.backgroundColors.forEach { c -> Swatch(c, style.backgroundColor.equals(c, true)) { update { s -> s.copy(backgroundColor = c) } } }
                    (listOf(style.backgroundColor) + recentColors).distinctBy { it.lowercase() }
                        .filter { c -> c != "transparent" && Style.backgroundColors.none { it.equals(c, true) } }.take(6)
                        .forEach { c -> Swatch(c, style.backgroundColor.equals(c, true)) { update { s -> s.copy(backgroundColor = c) } } }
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
                    val widths = if (hasFreedraw && !hasShape && !hasLinear) listOf(0.5, 1.0, 2.0, 4.0) else listOf(1.0, 2.0, 4.0)
                    widths.forEach { w -> WidthChip(w, style.strokeWidth == w) { update { s -> s.copy(strokeWidth = w) } } }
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

/** A saved pen: a stroke sample in its color and width. Tap to use, long-press to remove. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PresetChip(preset: PenPreset, selected: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, label = "preset")
    val color = Color(Colors.parse(preset.color))
    val removeLabel = stringResource(R.string.props_favorite_remove)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onRemove, onLongClickLabel = removeLabel, role = Role.RadioButton),
    ) {
        Canvas(Modifier.padding(horizontal = 12.dp, vertical = 14.dp).size(width = 34.dp, height = 16.dp)) {
            val w = if (preset.highlighter) size.height * 0.9f else (1.5f + preset.width.toFloat() * 2.2f).dp.toPx().coerceAtMost(size.height * 0.6f)
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(w / 2, size.height * 0.7f)
                cubicTo(size.width * 0.3f, -size.height * 0.1f, size.width * 0.6f, size.height * 1.1f, size.width - w / 2, size.height * 0.3f)
            }
            drawPath(path, color.copy(alpha = if (preset.highlighter) 0.45f else 1f), style = Stroke(width = w, cap = StrokeCap.Round))
        }
    }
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

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, label = "chip")
    val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

@Composable
private fun CustomSwatch(onClick: () -> Unit) {
    val label = stringResource(R.string.color_custom)
    dev.martinvergara.pizarra.ui.components.RainbowSwatch(
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    )
}

@Composable
private fun Swatch(css: String, selected: Boolean, onClick: () -> Unit) {
    // The selected color shows a ring inside its circle, so nothing grows past the row
    val ring by animateDpAsState(if (selected) 3.dp else 1.dp, label = "swatch")
    val transparent = css == "transparent"
    val color = Color(Colors.parse(css))
    val colorName = colorNames[css.lowercase()]?.let { stringResource(it) } ?: css
    Box(
        Modifier
            .size(36.dp)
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
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    ChipBox(selected, onClick) {
        Canvas(Modifier.size(width = 28.dp, height = 20.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), (width * 1.6).dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun LineChip(style: String, selected: Boolean, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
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
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, label = "chip")
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) { content() }
    }
}

@Suppress("unused")
private val handFont = FontFamily(Font(R.font.excalifont))

@Suppress("unused")
private fun Stroke.unused() = this
