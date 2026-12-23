package dev.martinvergara.pizarra.ui.dock

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.martinvergara.pizarra.ui.LocalSharedTransitionScope
import dev.martinvergara.pizarra.ui.theme.Motion
import kotlinx.coroutines.launch

/** Height of every bar, so the navigation and the tools are the same piece. */
val DockHeight = 60.dp

/**
 * The floating bar. There is one per screen, but they share their surface: going from the home
 * to a drawing, the navigation stretches into the tools while the icons cross over.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DockSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shared = LocalSharedTransitionScope.current
    val nav = LocalNavAnimatedContentScope.current
    Box(modifier) {
        val bounds = if (shared == null) Modifier else with(shared) {
            Modifier.sharedElement(rememberSharedContentState("dock"), nav, boundsTransform = { _, _ -> Motion.move() }, zIndexInOverlay = 1f)
        }
        Box(
            Modifier.matchParentSize().then(bounds).shadow(12.dp, CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
        Box(Modifier.overDock()) { content() }
    }
}

/** Keeps controls above the drawing that grows or shrinks under them, and slides them in. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.overDock(): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val nav = LocalNavAnimatedContentScope.current
    return with(shared) {
        with(nav) {
            this@overDock
                .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 2f)
                .animateEnterExit(enter = fadeIn(Motion.move()) + slideInVertically(Motion.move()) { it / 2 }, exit = fadeOut(Motion.lead()) + slideOutVertically(Motion.lead()) { it / 3 })
        }
    }
}

data class DockTab(val icon: ImageVector, val label: String)

private val Cell = 48.dp
private val LabelGap = 8.dp
private val LabelEnd = 8.dp

/**
 * Four places; the active one opens to show its name. The ink drop behind it is only drawn, not
 * laid out: its front edge leaves first and the back one catches up, so it stretches on the way.
 */
@Composable
fun NavDock(tabs: List<DockTab>, selected: Int, onSelect: (Int) -> Unit, showLabels: Boolean, maxWidth: Dp, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val labels = remember(tabs, style, density) { tabs.map { t -> with(density) { measurer.measure(t.label, style, maxLines = 1).size.width.toDp() + 1.dp } } }
    // With very large letters the name may not fit: icons only then
    val fits = Cell * tabs.size + (labels.maxOrNull() ?: 0.dp) + LabelGap + LabelEnd + 12.dp <= maxWidth
    val named = showLabels && fits
    fun width(i: Int) = if (i == selected && named) Cell + LabelGap + labels[i] + LabelEnd else Cell

    val start = with(density) { (0 until selected).fold(0.dp) { sum, i -> sum + width(i) }.toPx() }
    val end = start + with(density) { width(selected).toPx() }
    val left = remember { Animatable(start) }
    val right = remember { Animatable(end) }
    var last by remember { mutableIntStateOf(selected) }
    LaunchedEffect(start, end) {
        val forward = selected >= last
        last = selected
        launch { left.animateTo(start, if (forward) Motion.trail() else Motion.lead()) }
        launch { right.animateTo(end, if (forward) Motion.lead() else Motion.trail()) }
    }
    val ink = MaterialTheme.colorScheme.primary
    DockSurface(modifier) {
        Row(
            Modifier.height(DockHeight).padding(6.dp).selectableGroup().drawBehind {
                drawRoundRect(ink, Offset(left.value, 0f), Size((right.value - left.value).coerceAtLeast(size.height * 0.6f), size.height), CornerRadius(size.height / 2))
            },
        ) {
            tabs.forEachIndexed { i, tab ->
                val on = i == selected
                val w by animateDpAsState(width(i), Motion.move(), label = "tab")
                val color by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tab color")
                val shown by animateFloatAsState(if (on && named) 1f else 0f, Motion.move(), label = "tab name")
                Row(
                    Modifier.width(w).height(Cell)
                        .selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(i) }
                        .semantics { contentDescription = tab.label },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(Cell), contentAlignment = Alignment.Center) { Icon(tab.icon, null, Modifier.size(22.dp), tint = color) }
                    if (shown > 0.01f) {
                        Text(tab.label, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = Modifier.alpha(shown.coerceIn(0f, 1f)))
                    }
                }
            }
        }
    }
}

/** A round button that floats next to the bar. */
@Composable
fun DockButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) { DockIcon(icon, label, enabled, onClick) }
}

/** Two or more buttons in one small pill (undo and redo). */
@Composable
fun DockGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.height(48.dp).shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        horizontalArrangement = Arrangement.Center,
    ) { content() }
}

@Composable
fun DockIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val alpha by animateFloatAsState(if (enabled) 1f else 0.38f, label = "enabled")
    androidx.compose.material3.IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(icon, label, Modifier.size(22.dp).alpha(alpha), tint = MaterialTheme.colorScheme.onSurface)
    }
}
