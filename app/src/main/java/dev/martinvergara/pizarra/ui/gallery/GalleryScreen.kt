package dev.martinvergara.pizarra.ui.gallery

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.LocalAppSettings
import kotlinx.coroutines.launch

@Composable
fun GalleryScreen(onNewDrawing: () -> Unit, onOpenSettings: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val comingSoon = stringResource(R.string.coming_soon)
    val hand = LocalAppSettings.current.hand

    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(top = 40.dp),
        ) {
            Text(stringResource(R.string.gallery_title), style = MaterialTheme.typography.displayMedium)
            Text(
                stringResource(R.string.gallery_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        EmptyState(
            modifier = Modifier.align(Alignment.Center),
            onConnect = { scope.launch { snackbar.showSnackbar(comingSoon) } },
        )

        // Everything you tap lives at the bottom, within reach of the thumb
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            SnackbarHost(snackbar)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val settingsButton = @Composable {
                    FilledTonalIconButton(onClick = onOpenSettings, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                    }
                }
                val newButton = @Composable {
                    ExtendedFloatingActionButton(
                        onClick = onNewDrawing,
                        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        text = { Text(stringResource(R.string.gallery_new_drawing)) },
                    )
                }
                // Outside the canvas you browse with the writing hand's thumb: main action on its side
                if (hand == Hand.Right) {
                    settingsButton(); newButton()
                } else {
                    newButton(); settingsButton()
                }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier, onConnect: () -> Unit) {
    Column(
        modifier.widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Squiggle(Modifier.size(width = 160.dp, height = 64.dp))
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.gallery_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.gallery_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(onClick = onConnect) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.gallery_connect_vault))
        }
    }
}

/** A hand-drawn line that draws itself when the gallery opens. */
@Composable
private fun Squiggle(modifier: Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow))
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.graphicsLayer { alpha = 0.4f + 0.6f * progress.value }) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0.04f * w, 0.62f * h)
            cubicTo(0.18f * w, 0.05f * h, 0.30f * w, 1.0f * h, 0.46f * w, 0.48f * h)
            cubicTo(0.60f * w, 0.02f * h, 0.70f * w, 0.95f * h, 0.84f * w, 0.42f * h)
            quadraticTo(0.90f * w, 0.25f * h, 0.96f * w, 0.36f * h)
        }
        val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
        val partial = Path()
        measure.getSegment(0f, measure.length * progress.value, partial, true)
        drawPath(partial, color, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round))
        if (progress.value > 0.98f) {
            drawCircle(color, radius = 5.dp.toPx(), center = Offset(0.96f * w, 0.36f * h))
        }
    }
}
