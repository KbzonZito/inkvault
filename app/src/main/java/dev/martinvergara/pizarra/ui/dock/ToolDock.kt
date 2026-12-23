package dev.martinvergara.pizarra.ui.dock

import kotlin.math.roundToInt
import kotlin.math.abs
import dev.martinvergara.pizarra.settings.PenSet
import dev.martinvergara.pizarra.ui.components.rememberTick
import androidx.compose.material3.HorizontalDivider
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.editor.EditorState
import dev.martinvergara.pizarra.editor.LinearKind
import dev.martinvergara.pizarra.editor.PenKind
import dev.martinvergara.pizarra.editor.ShapeKind
import dev.martinvergara.pizarra.editor.Tool
import dev.martinvergara.pizarra.render.SceneRenderer
import dev.martinvergara.pizarra.settings.PenPreset
import dev.martinvergara.pizarra.ui.editor.colorName
import dev.martinvergara.pizarra.ui.theme.Motion
import dev.martinvergara.pizarra.ui.theme.TintaIcons
import kotlinx.coroutines.launch

/** Which edge the bar rests on: pens rise away from it, toward the canvas. */
enum class DockEdge { Bottom, Left, Right }

private val PenWidth = 48.dp
private val ToolSize = 48.dp
private val Pad = 8.dp
private val Gap = 9.dp

/** Room the bar needs along its length. */
fun toolDockLength(pens: Int) = Pad * 2 + PenWidth * pens + Gap + ToolSize * 4

val PenKind.label get() = when (this) {
    PenKind.Pen -> R.string.pen_pen
    PenKind.Pencil -> R.string.pen_pencil
    PenKind.Highlighter -> R.string.pen_highlighter
}

/**
 * The drawing tools: your pens stand in the bar like in a case, and the one in your hand rises.
 * Tapping what is already in use opens its options. Sliding on it toward the canvas makes it
 * thicker, and back, thinner. Holding a pen opens its menu; holding and dragging changes its place.
 */
@Composable
fun ToolDock(
    state: EditorState, pens: List<PenPreset>, slots: Int, renderer: SceneRenderer, edge: DockEdge,
    onPen: (Int) -> Unit, onTool: (Tool) -> Unit, onPensChange: (List<PenPreset>, Int) -> Unit,
    /** A new width for the pen in the hand. */
    onWidth: (Double) -> Unit, sets: List<String>, set: Int, onSet: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val vertical = edge != DockEdge.Bottom
    // The pen in use is always in sight: if it is further back, it takes the last place
    val shown = remember(pens, slots, state.penIndex) {
        val n = minOf(slots, pens.size)
        (0 until n).toMutableList().also { if (state.penIndex in n until pens.size) it[n - 1] = state.penIndex }
    }
    val drawing = state.tool == Tool.Pen
    val tools = listOf(Tool.Select, state.shapeTool, Tool.Text, Tool.Eraser)
    val active = tools.indexOf(state.tool)

    val start = remember { Animatable(active.coerceAtLeast(0).toFloat()) }
    val end = remember { Animatable(active.coerceAtLeast(0).toFloat()) }
    var last by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        val target = active.toFloat()
        if (active >= 0) {
            if (last < 0) { start.snapTo(target); end.snapTo(target) } else {
                val forward = active > last
                launch { start.animateTo(target, if (forward) Motion.trail() else Motion.lead()) }
                launch { end.animateTo(target, if (forward) Motion.lead() else Motion.trail()) }
            }
        }
        last = active
    }
    val drop by animateFloatAsState(if (active >= 0) 1f else 0f, Motion.move(), label = "drop")
    val ink = MaterialTheme.colorScheme.primary
    val divider = MaterialTheme.colorScheme.outlineVariant

    // A pen on its way to another place: which one, and how far along the bar
    var dragged by remember { mutableIntStateOf(-1) }
    var dragBy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pens) { dragged = -1; dragBy = 0f }
    val cell = with(LocalDensity.current) { PenWidth.toPx() }
    val target = if (dragged < 0) -1 else (dragged + (dragBy / cell).roundToInt()).coerceIn(shown.indices)
    val penCells = @Composable {
        shown.forEachIndexed { place, i -> Pen(
            pens[i], drawing && i == state.penIndex, renderer, edge,
            shift = when {
                dragged < 0 -> null
                place == dragged -> dragBy
                place in (dragged + 1)..target -> -cell
                place in target until dragged -> cell
                else -> 0f
            },
            onDrag = { by -> dragged = place; dragBy += by },
            onDrop = {
                val to = shown.getOrElse(target) { i }
                // The pens stay where they were dropped until the new order arrives
                if (to == i) { dragged = -1; dragBy = 0f } else {
                    dragBy = (target - place) * cell
                    onPensChange(pens.toMutableList().apply { add(to, removeAt(i)) }, movedIndex(state.penIndex, i, to))
                }
            },
            onWidth = onWidth, sets = sets, set = set, onSet = onSet,
            canMoveBack = i > 0, canMoveOn = i < pens.lastIndex, canRemove = pens.size > 1,
            onMove = { by -> onPensChange(pens.toMutableList().apply { add(i + by, removeAt(i)) }, movedIndex(state.penIndex, i, i + by)) },
            onRemove = { onPensChange(pens.filterIndexed { j, _ -> j != i }, if (state.penIndex > i) state.penIndex - 1 else state.penIndex.coerceAtMost(pens.size - 2)) },
        ) { onPen(i) } }
    }
    val toolCells = @Composable { for (tool in tools) ToolCell(tool, state, tool == state.tool) { onTool(tool) } }
    val line = @Composable {
        Box(if (vertical) Modifier.padding(vertical = 4.dp).size(width = 24.dp, height = 1.dp).background(divider) else Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 24.dp).background(divider))
    }
    val drops = Modifier.drawBehind {
        if (drop <= 0.01f) return@drawBehind
        val cell = ToolSize.toPx()
        val inset = 2.dp.toPx()
        val a = start.value * cell + inset
        val b = (end.value + 1) * cell - inset
        val d = cell - inset * 2
        drawRoundRect(
            ink.copy(alpha = drop.coerceIn(0f, 1f)), if (vertical) Offset(inset, a) else Offset(a, inset),
            if (vertical) Size(d, (b - a).coerceAtLeast(d)) else Size((b - a).coerceAtLeast(d), d), CornerRadius(d / 2),
        )
    }
    DockSurface(modifier) {
        val clip = Modifier.penCase(edge)
        if (vertical) Column(clip.padding(vertical = Pad).size(DockHeight, toolDockLength(shown.size) - Pad * 2), horizontalAlignment = Alignment.CenterHorizontally) {
            penCells(); line(); Column(drops) { toolCells() }
        } else Row(clip.padding(horizontal = Pad).size(toolDockLength(shown.size) - Pad * 2, DockHeight), verticalAlignment = Alignment.CenterVertically) {
            penCells(); line(); Row(drops) { toolCells() }
        }
    }
}

/** Where the pen in use ends up when the pen at [from] moves to [to]. */
internal fun movedIndex(current: Int, from: Int, to: Int) = when {
    current == from -> to
    from < current && to >= current -> current - 1
    from > current && to <= current -> current + 1
    else -> current
}

/** Lets pens stick out over the canvas, but not under the bar's round edge. */
private fun Modifier.penCase(edge: DockEdge) = drawWithContent {
    val r = CornerRadius(minOf(size.width, size.height) / 2)
    val out = 60.dp.toPx()
    val path = Path().apply {
        addRoundRect(when (edge) {
            DockEdge.Bottom -> RoundRect(Rect(0f, -out, size.width, size.height), bottomLeft = r, bottomRight = r)
            DockEdge.Left -> RoundRect(Rect(0f, 0f, size.width + out, size.height), topLeft = r, bottomLeft = r)
            DockEdge.Right -> RoundRect(Rect(-out, 0f, size.width, size.height), topRight = r, bottomRight = r)
        })
    }
    clipPath(path) { this@drawWithContent.drawContent() }
}

private class PenGestures(val pen: PenPreset, val inHand: Boolean, val onDrag: (Float) -> Unit, val onDrop: () -> Unit, val onWidth: (Double) -> Unit)

/** Names of the pen sets; the first two come with one. */
@Composable
fun penSetNames(sets: List<PenSet>): List<String> = sets.mapIndexed { i, s ->
    s.name.ifEmpty { when (i) { 0 -> stringResource(R.string.pen_set_notes); 1 -> stringResource(R.string.pen_set_diagrams); else -> stringResource(R.string.pen_set_numbered, i + 1) } }
}

private class PenShape(body: String, neck: String, tip: String) {
    val body = PathParser().parsePathString(body).toPath()
    val neck = PathParser().parsePathString(neck).toPath()
    val tip = PathParser().parsePathString(tip).toPath()
}

private val penShapes by lazy {
    mapOf(
        PenKind.Pen to PenShape("M12 24H24L27 37V120H9V37Z", "M18 4 23.5 24H12.5Z", "M9 48H27V51H9Z"),
        PenKind.Pencil to PenShape("M9.5 32H26.5V120H9.5Z", "M15.6 12H20.4L26.5 32H9.5Z", "M18 4 20.4 12H15.6Z"),
        PenKind.Highlighter to PenShape("M8 32H28V120H8Z", "M11.5 18H24.5V32H11.5Z", "M14 9 22 4.5V18H14Z"),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Pen(
    pen: PenPreset, inHand: Boolean, renderer: SceneRenderer, edge: DockEdge,
    /** Where it is drawn while a pen is being dragged; null when none is. */
    shift: Float?, onDrag: (Float) -> Unit, onDrop: () -> Unit, onWidth: (Double) -> Unit,
    sets: List<String>, set: Int, onSet: (Int) -> Unit,
    canMoveBack: Boolean, canMoveOn: Boolean, canRemove: Boolean, onMove: (Int) -> Unit, onRemove: () -> Unit, onClick: () -> Unit,
) {
    val tick = rememberTick()
    // The gesture outlives recompositions, so it reads the latest of everything
    val now by rememberUpdatedState(PenGestures(pen, inHand, onDrag, onDrop, onWidth))
    var pressed by remember { mutableStateOf(false) }
    var lifted by remember { mutableStateOf(false) }
    var sizing by remember { mutableStateOf(false) }
    val sizeShown by animateFloatAsState(if (sizing) 1f else 0f, label = "size")
    val slide by animateFloatAsState(shift ?: 0f, if (shift == null || lifted) snap() else Motion.move(), label = "slide")
    var menu by remember { mutableStateOf(false) }
    val rise by animateFloatAsState(if (inHand) 1f else 0f, Motion.rise(), label = "pen")
    // The color it will draw with on this paper
    val color by animateColorAsState(Color(renderer.penColor(pen.color, if (pen.kind == PenKind.Highlighter) 40.0 else 100.0)), label = "pen color")
    val metal = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val bar = MaterialTheme.colorScheme.surfaceContainerHigh
    val rim = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val name = stringResource(R.string.pen_named, stringResource(pen.kind.label), colorName(pen.color))
    val vertical = edge != DockEdge.Bottom
    Box(
        Modifier.size(if (vertical) DockHeight else PenWidth, if (vertical) PenWidth else DockHeight)
            .zIndex(if (lifted) 1f else 0f)
            .graphicsLayer { if (vertical) translationY = slide else translationX = slide; val s = if (lifted) 1.08f else 1f; scaleX = s; scaleY = s }
            .pointerInput(edge) {
                val step = 22.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    pressed = true
                    var moved = false
                    var along = 0f
                    var out = 0f
                    var width = 0
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) { if (sizing || lifted) change.consume(); break }
                            val d = change.positionChange()
                            val a = if (vertical) d.y else d.x
                            along += a
                            out += when (edge) { DockEdge.Bottom -> -d.y; DockEdge.Left -> d.x; DockEdge.Right -> -d.x }
                            if (lifted) {
                                if (!moved && abs(along) > viewConfiguration.touchSlop) { moved = true; now.onDrag(along) } else if (moved) now.onDrag(a)
                                change.consume()
                            } else if (sizing) {
                                val steps = (out / step).toInt()
                                if (steps != 0) {
                                    out -= steps * step
                                    val next = (width + steps).coerceIn(PenPreset.widths.indices)
                                    if (next != width) { width = next; now.onWidth(PenPreset.widths[next]); tick() }
                                }
                                change.consume()
                            } else if (now.inHand && abs(out) > viewConfiguration.touchSlop && abs(out) > abs(along)) {
                                sizing = true
                                out = 0f
                                width = PenPreset.widths.indices.minBy { abs(PenPreset.widths[it] - now.pen.width) }
                                change.consume()
                            }
                        }
                    } finally {
                        if (lifted) { if (moved) now.onDrop() else menu = true }
                        pressed = false; lifted = false; sizing = false
                    }
                }
            }
            .combinedClickable(
                remember { MutableInteractionSource() }, null, role = Role.RadioButton,
                onLongClickLabel = stringResource(R.string.pen_arrange), onLongClick = { if (pressed) { lifted = true; tick() } else menu = true }, onClick = onClick,
            )
            .semantics { contentDescription = name; selected = inHand },
    ) {
        val strokeColor = Color(renderer.penColor(pen.color, if (pen.kind == PenKind.Highlighter) 40.0 else 100.0))
        Canvas(Modifier.fillMaxSize()) {
            // The width it will have, over the pen while it changes
            if (sizeShown > 0.01f) withTransform({
                when (edge) {
                    DockEdge.Bottom -> translate(size.width / 2, size.height)
                    DockEdge.Left -> { translate(0f, size.height / 2); rotate(90f, Offset.Zero) }
                    DockEdge.Right -> { translate(size.width, size.height / 2); rotate(-90f, Offset.Zero) }
                }
            }) {
                val at = Offset(0f, -(DockHeight + 38.dp).toPx())
                drawCircle(rim, 17.dp.toPx() * sizeShown, at)
                drawCircle(bar, 16.dp.toPx() * sizeShown, at)
                drawCircle(strokeColor, (pen.width * 4.25 / 2).dp.toPx().coerceIn(1.2.dp.toPx(), 13.dp.toPx()) * sizeShown, at)
            }
            val shape = penShapes.getValue(pen.kind)
            val k = 0.89f * density
            withTransform({
                // Drawn standing on the bottom edge, then turned to face the canvas
                when (edge) {
                    DockEdge.Bottom -> translate(size.width / 2, size.height)
                    DockEdge.Left -> { translate(0f, size.height / 2); rotate(90f, Offset.Zero) }
                    DockEdge.Right -> { translate(size.width, size.height / 2); rotate(-90f, Offset.Zero) }
                }
                scale(k, k, Offset.Zero)
                translate(-18f, -(60f + 28f * rise))
            }) {
                drawPath(shape.body, color)
                drawPath(shape.neck, metal)
                drawPath(shape.tip, if (pen.kind == PenKind.Pen) bar else color)
                // Pens as pale as the paper still show their outline
                drawPath(shape.body, rim, style = androidx.compose.ui.graphics.drawscope.Stroke(0.8f))
            }
        }
        DropdownMenu(
            menu, { menu = false }, shape = MaterialTheme.shapes.large, containerColor = bar,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            if (canMoveBack) DropdownMenuItem({ Text(stringResource(R.string.pen_move_back)) }, { onMove(-1); menu = false })
            if (canMoveOn) DropdownMenuItem({ Text(stringResource(R.string.pen_move_on)) }, { onMove(1); menu = false })
            if (canRemove) DropdownMenuItem({ Text(stringResource(R.string.props_favorite_remove)) }, { onRemove(); menu = false })
            if (sets.size > 1) {
                HorizontalDivider()
                sets.forEachIndexed { j, name ->
                    DropdownMenuItem({ Text(name) }, { if (j != set) onSet(j); menu = false }, trailingIcon = if (j == set) ({ Icon(TintaIcons.Check, null, Modifier.size(18.dp)) }) else null)
                }
            }
        }
    }
}

@Composable
private fun ToolCell(tool: Tool, state: EditorState, on: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tool")
    val (icon, label) = toolLook(tool, state)
    Box(
        Modifier.size(ToolSize).selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, stringResource(label), Modifier.size(22.dp), tint = color) }
}

private fun toolLook(tool: Tool, state: EditorState): Pair<ImageVector, Int> = when (tool) {
    Tool.Select -> TintaIcons.Select to R.string.tool_select
    Tool.Shapes -> state.shapeKind.icon to R.string.tool_shapes
    Tool.Arrow -> state.linearKind.icon to R.string.tool_shapes
    Tool.Text -> TintaIcons.Text to R.string.tool_text
    Tool.Eraser -> TintaIcons.Eraser to R.string.tool_eraser
    Tool.Pen -> TintaIcons.Drawings to R.string.tool_pen
}

val ShapeKind.icon get() = when (this) {
    ShapeKind.Rectangle -> TintaIcons.Rectangle
    ShapeKind.Ellipse -> TintaIcons.Ellipse
    ShapeKind.Diamond -> TintaIcons.Diamond
}

val LinearKind.icon get() = if (this == LinearKind.Arrow) TintaIcons.Arrow else TintaIcons.Line
