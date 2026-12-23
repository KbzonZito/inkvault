package dev.martinvergara.pizarra.ui

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.martinvergara.pizarra.ui.theme.LocalTinta
import dev.martinvergara.pizarra.ui.theme.Motion
import dev.martinvergara.pizarra.ui.theme.sheet

/** The app-wide shared transition scope, so a gallery card can grow into its editor. */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Stands for a drawing that does not exist yet: its "card" is the + button. */
const val NEW_DRAWING = "new"

/**
 * Links a drawing's sheet in the home and its editor: opening it, the sheet grows into the
 * editor; going back, the editor shrinks into the sheet. The editor scales instead of
 * re-measuring, so the canvas keeps its real size during the animation.
 */
@Composable
fun Modifier.sharedDrawing(uri: String?, isEditor: Boolean = false, corner: Dp = LocalTinta.current.corners.sheet): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    if (uri == null) return this
    val animated = LocalNavAnimatedContentScope.current
    return with(shared) {
        this@sharedDrawing.sharedBounds(
            rememberSharedContentState("drawing:$uri"),
            animated,
            boundsTransform = { _, _ -> Motion.move() },
            resizeMode = if (isEditor) SharedTransitionScope.ResizeMode.scaleToBounds() else SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(corner)),
        )
    }
}
