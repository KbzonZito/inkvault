package dev.martinvergara.pizarra.ui

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/** The app-wide shared transition scope, so a gallery card can grow into its editor. */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * Links a drawing's gallery card and its editor: opening it, the card grows into the editor;
 * going back, the editor shrinks into the card. The editor scales instead of re-measuring, so
 * the canvas keeps its real size during the animation.
 */
@Composable
fun Modifier.sharedDrawing(uri: String?, isEditor: Boolean = false): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    if (uri == null) return this
    val animated = LocalNavAnimatedContentScope.current
    return with(shared) {
        this@sharedDrawing.sharedBounds(
            rememberSharedContentState("drawing:$uri"),
            animated,
            resizeMode = if (isEditor) SharedTransitionScope.ResizeMode.scaleToBounds() else SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(20.dp)),
        )
    }
}
