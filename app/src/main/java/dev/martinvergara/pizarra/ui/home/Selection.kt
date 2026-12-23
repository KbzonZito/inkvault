package dev.martinvergara.pizarra.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.ui.dock.DockHeight
import dev.martinvergara.pizarra.ui.dock.DockIcon
import dev.martinvergara.pizarra.ui.gallery.GalleryViewModel
import dev.martinvergara.pizarra.ui.theme.TintaIcons
import kotlinx.coroutines.delay

/** Takes the place of the bar while drawings are being picked. */
@Composable
fun SelectionDock(count: Int, allPinned: Boolean, onClose: () -> Unit, onPin: () -> Unit, onShare: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.height(DockHeight).shadow(12.dp, CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = pluralStringResource(R.plurals.selected_count, count, count)
        DockIcon(TintaIcons.Close, stringResource(R.string.select_done), onClick = onClose)
        Text(
            count.toString(), style = MaterialTheme.typography.titleMedium, maxLines = 1,
            modifier = Modifier.widthIn(min = 32.dp).padding(end = 8.dp).semantics { contentDescription = label; liveRegion = LiveRegionMode.Polite },
        )
        val any = count > 0
        DockIcon(Icons.Outlined.PushPin, stringResource(if (allPinned) R.string.action_unpin else R.string.action_pin), any, onPin)
        DockIcon(Icons.Outlined.Share, stringResource(R.string.menu_export_png), any, onShare)
        DockIcon(TintaIcons.Folders, stringResource(R.string.action_move), any, onMove)
        DockIcon(Icons.Outlined.Delete, stringResource(R.string.action_delete), any, onDelete)
    }
}

/** What just happened to some drawings, with a way back for a few seconds. */
@Composable
fun UndoNotice(done: GalleryViewModel.Done?, onForget: (GalleryViewModel.Done) -> Unit, onUndo: () -> Unit) {
    // Keeps its words while it fades away
    var shown by remember { mutableStateOf(done) }
    if (done != null) shown = done
    val a11y = LocalAccessibilityManager.current
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        delay(a11y?.calculateRecommendedTimeoutMillis(6_000, containsText = true, containsControls = true) ?: 6_000)
        onForget(done)
    }
    AnimatedVisibility(done != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut(tween(120))) {
        val what = shown ?: return@AnimatedVisibility
        val one = what.before.singleOrNull()?.name
        val folder = what.folder?.let { folderLabel(it) }
        val text = when {
            folder == null -> if (one != null) stringResource(R.string.done_deleted, one) else pluralStringResource(R.plurals.done_deleted_many, what.before.size, what.before.size)
            one != null -> stringResource(R.string.done_moved, one, folder)
            else -> pluralStringResource(R.plurals.done_moved_many, what.before.size, what.before.size, folder)
        }
        Row(
            Modifier.widthIn(max = 480.dp).shadow(6.dp, MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.large)
                .heightIn(min = 52.dp).padding(start = 18.dp, end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text, color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
            TextButton(onClick = onUndo) { Text(stringResource(R.string.editor_undo), color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}

/** Two fingers opening or closing call [onStep] with 1 or -1 for every step of about a third. */
fun Modifier.pinchSteps(onStep: (Int) -> Unit) = pointerInput(onStep) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                // The list must not scroll or open a drawing meanwhile
                event.changes.forEach { it.consume() }
                if (zoom > 1.3f) { onStep(1); zoom = 1f } else if (zoom < 0.77f) { onStep(-1); zoom = 1f }
            }
        } while (event.changes.any { it.pressed })
    }
}
