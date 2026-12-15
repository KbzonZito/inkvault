package dev.martinvergara.pizarra.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.ui.components.rememberTick
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor

enum class Tool(private val vector: ImageVector?, private val drawable: Int, val label: Int) {
    Select(Icons.Outlined.HighlightAlt, 0, R.string.tool_select),
    Pen(Icons.Outlined.Draw, 0, R.string.tool_pen),
    Shapes(Icons.Outlined.Category, 0, R.string.tool_shapes),
    Arrow(Icons.Outlined.ArrowOutward, 0, R.string.tool_arrow),
    Text(Icons.Outlined.TextFields, 0, R.string.tool_text),
    Eraser(null, R.drawable.ic_eraser, R.string.tool_eraser),
    ;

    val icon: ImageVector @Composable get() = vector ?: ImageVector.vectorResource(drawable)
}

/** Wide screens (tablet in landscape) get a vertical toolbar on the free hand's edge. */
private val WideLayout = 840.dp

@Composable
fun EditorScreen(path: String?, onBack: () -> Unit) {
    var tool by rememberSaveable { mutableStateOf(Tool.Pen) }
    val camera = remember { Camera() }
    val scope = rememberCoroutineScope()
    val hand = LocalAppSettings.current.hand
    val tick = rememberTick()
    val selectTool: (Tool) -> Unit = { if (it != tool) { tool = it; tick() } }
    val resetView: () -> Unit = { scope.launch { camera.reset() } }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        DotGrid(camera, Modifier.fillMaxSize())
        Hint(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 12.dp))

        val wide = maxWidth >= WideLayout
        // The pen hand draws; the other hand reaches for the tools
        if (wide) {
            val edge = if (hand == Hand.Right) Alignment.CenterStart else Alignment.CenterEnd
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Toolbar(tool, selectTool, vertical = true, modifier = Modifier.align(edge))
                Column(
                    // Same width as the toolbar, so everything lines up on one axis
                    Modifier
                        .align(if (hand == Hand.Right) Alignment.BottomStart else Alignment.BottomEnd)
                        .width(64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ResetViewButton(camera.isMoved, resetView)
                    HistoryButtons(vertical = true)
                    BackButton(onBack)
                }
            }
        } else {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val history = @Composable { HistoryButtons(vertical = false) }
                    val back = @Composable { BackButton(onBack) }
                    if (hand == Hand.Right) history() else back()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ResetViewButton(camera.isMoved, resetView)
                    }
                    if (hand == Hand.Right) back() else history()
                }
                Toolbar(tool, selectTool, vertical = false, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun Toolbar(selected: Tool, onSelect: (Tool) -> Unit, vertical: Boolean, modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = fadeIn() + if (vertical) slideInHorizontally { -it / 2 } else slideInVertically { it },
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            val buttons = @Composable {
                Tool.entries.forEach { ToolButton(it, it == selected, vertical) { onSelect(it) } }
            }
            if (vertical) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
            } else {
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
            }
        }
    }
}

/** The selected tool stretches into a pill; springs give it a little bounce. */
@Composable
private fun ToolButton(tool: Tool, selected: Boolean, vertical: Boolean, onClick: () -> Unit) {
    val springy = spring<Dp>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
    val long by animateDpAsState(if (selected) 60.dp else 44.dp, springy, label = "length")
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "container",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "content",
    )
    val label = stringResource(tool.label)
    Box(
        Modifier
            .then(if (vertical) Modifier.size(width = 48.dp, height = long) else Modifier.size(width = long, height = 48.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .clickable(role = Role.RadioButton, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(tool.icon, contentDescription = label, tint = content)
    }
}

@Composable
private fun HistoryButtons(vertical: Boolean) {
    // Undo/redo arrive with the drawing tools; shown now so the layout is final
    val undo = @Composable {
        IconButton(onClick = {}, enabled = false) {
            Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.editor_undo))
        }
    }
    val redo = @Composable {
        IconButton(onClick = {}, enabled = false) {
            Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.editor_redo))
        }
    }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        if (vertical) Column { undo(); redo() } else Row { undo(); redo() }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    FilledTonalIconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.editor_back))
    }
}

@Composable
private fun ResetViewButton(visible: Boolean, onClick: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
        FilledTonalIconButton(onClick = onClick) {
            Icon(Icons.Outlined.CenterFocusStrong, stringResource(R.string.editor_reset_view))
        }
    }
}

@Composable
private fun Hint(modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400); visible = true
        delay(5000); visible = false
    }
    AnimatedVisibility(visible, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut()) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.inverseSurface) {
            Text(
                stringResource(R.string.editor_hint),
                modifier = Modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Pan and zoom of the infinite canvas. */
private class Camera {
    val offset = Animatable(Offset.Zero, Offset.VectorConverter)
    val scale = Animatable(1f)
    val isMoved: Boolean get() = offset.value.getDistance() > 1f || scale.value !in 0.98f..1.02f

    suspend fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val newScale = (scale.value * zoom).coerceIn(0.1f, 8f)
        val factor = newScale / scale.value
        // Zoom around the fingers: the point under them stays put
        val newOffset = (offset.value - centroid) * factor + centroid + pan
        scale.snapTo(newScale)
        offset.snapTo(newOffset)
    }

    suspend fun reset() {
        val motion = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)
        kotlinx.coroutines.coroutineScope {
            launch { scale.animateTo(1f, motion) }
            launch { offset.animateTo(Offset.Zero, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
        }
    }
}

@Composable
private fun DotGrid(camera: Camera, modifier: Modifier) {
    val dot = MaterialTheme.colorScheme.outlineVariant
    val scope = rememberCoroutineScope()
    Canvas(
        modifier.pointerInput(Unit) {
            detectTransformGestures { centroid, pan, zoom, _ ->
                scope.launch { camera.transform(centroid, pan, zoom) }
            }
        },
    ) {
        val scale = camera.scale.value
        val offset = camera.offset.value
        var spacing = 28.dp.toPx() * scale
        // When zoomed far out, skip dots so the grid never turns into noise
        while (spacing < 14.dp.toPx()) spacing *= 4
        val radius = (1.6.dp.toPx() * scale).coerceIn(0.8.dp.toPx(), 2.4.dp.toPx())
        val startX = offset.x - floor(offset.x / spacing) * spacing
        val startY = offset.y - floor(offset.y / spacing) * spacing
        var x = startX
        while (x < size.width) {
            var y = startY
            while (y < size.height) {
                drawCircle(dot, radius, Offset(x, y))
                y += spacing
            }
            x += spacing
        }
    }
}
