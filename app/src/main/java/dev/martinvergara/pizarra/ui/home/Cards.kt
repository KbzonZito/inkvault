package dev.martinvergara.pizarra.ui.home

import dev.martinvergara.pizarra.ui.theme.TintaIcons
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.ui.sharedDrawing
import dev.martinvergara.pizarra.ui.theme.LocalTinta
import dev.martinvergara.pizarra.ui.theme.isCanvasDark
import dev.martinvergara.pizarra.ui.theme.paperPattern

/** What the lists of drawings share: thumbnails, pins and what a tap does. */
class DrawingCards(
    val thumbnail: (DrawingRef, Boolean) -> Bitmap?,
    val request: (DrawingRef, Boolean) -> Unit,
    val isPinned: (DrawingRef) -> Boolean,
    val open: (DrawingRef) -> Unit,
    val actions: (DrawingRef) -> Unit,
    /** Drawings picked so far, or null when nobody is picking. */
    val selected: Set<String>? = null,
)

@Composable
fun folderLabel(folder: String) = if (folder.isEmpty()) stringResource(R.string.folder_root) else folder.substringAfterLast('/')

@Composable
private fun subtitle(ref: DrawingRef): String {
    val date = DateUtils.getRelativeTimeSpanString(ref.lastModified, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    return if (ref.folder.isNotEmpty()) "$date · ${folderLabel(ref.folder)}" else date
}

/** A drawing on its paper. [shared] is off for lists on their way out, so only one grows into the editor. */
@Composable
fun Sheet(ref: DrawingRef, cards: DrawingCards, modifier: Modifier = Modifier, large: Boolean = false, shared: Boolean = true) {
    LaunchedEffect(ref.uri, ref.lastModified, large, LocalAppSettings.current.isCanvasDark()) { cards.request(ref, large) }
    val look = LocalTinta.current
    val settings = LocalAppSettings.current
    val paper = settings.paper(settings.isCanvasDark(), ref.folder)
    val picked = cards.selected?.contains(ref.uri)
    val ring by animateColorAsState(if (picked == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), label = "ring")
    val thumb = cards.thumbnail(ref, large)
    Box(
        modifier.then(if (shared) Modifier.sharedDrawing(ref.uri) else Modifier).clip(look.sheet)
            .background(Color(paper.sheet)).then(if (large) Modifier.paperPattern(settings.pattern(ref.folder), paper) else Modifier)
            .border(if (picked == true) 2.5.dp else 1.dp, ring, look.sheet),
        contentAlignment = Alignment.Center,
    ) {
        if (thumb != null) Image(thumb.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(if (large) 20.dp else 10.dp))
        else Squiggle(Modifier.size(width = 64.dp, height = 28.dp), animate = false)
        if (cards.isPinned(ref)) {
            Icon(
                Icons.Filled.PushPin, stringResource(R.string.gallery_pinned), tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp),
            )
        }
        if (picked != null) Box(
            Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp).clip(CircleShape)
                .background(if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                .border(1.dp, if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (picked) Icon(TintaIcons.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.opens(ref: DrawingRef, cards: DrawingCards) = combinedClickable(
    onLongClickLabel = stringResource(R.string.action_more),
    onClick = { cards.open(ref) }, onLongClick = { cards.actions(ref) },
).semantics { cards.selected?.let { selected = ref.uri in it } }

/** Sheet with its name under it. No card around: the paper is the card. */
@Composable
fun DrawingCard(ref: DrawingRef, cards: DrawingCards, modifier: Modifier = Modifier, large: Boolean = false, shared: Boolean = true) {
    Column(modifier.clip(LocalTinta.current.sheet).opens(ref, cards), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Sheet(ref, cards, Modifier.fillMaxWidth().aspectRatio(if (large) 16f / 10f else 4f / 3f), large, shared)
        Column(Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp)) {
            Text(ref.name, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle(ref), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun DrawingRow(ref: DrawingRef, cards: DrawingCards, modifier: Modifier = Modifier, shared: Boolean = true, snippet: Snippet? = null) {
    Row(
        modifier.fillMaxWidth().clip(LocalTinta.current.sheet).opens(ref, cards).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Sheet(ref, cards, Modifier.width(88.dp).aspectRatio(4f / 3f), shared = shared)
        Column(Modifier.weight(1f)) {
            Text(ref.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (snippet != null) Text(
                buildAnnotatedString {
                    append(snippet.text)
                    addStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold), snippet.match.first, snippet.match.last + 1)
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle(ref), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A hand-drawn line that draws itself when it appears. */
@Composable
fun Squiggle(modifier: Modifier, animate: Boolean = true) {
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow))
    }
    val color = MaterialTheme.colorScheme.primary.copy(alpha = if (animate) 1f else 0.35f)
    Canvas(modifier.graphicsLayer { alpha = 0.4f + 0.6f * progress.value }) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0.04f * w, 0.62f * h)
            cubicTo(0.18f * w, 0.05f * h, 0.30f * w, 1.0f * h, 0.46f * w, 0.48f * h)
            cubicTo(0.60f * w, 0.02f * h, 0.70f * w, 0.95f * h, 0.84f * w, 0.42f * h)
            quadraticTo(0.90f * w, 0.25f * h, 0.96f * w, 0.36f * h)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val partial = Path()
        measure.getSegment(0f, measure.length * progress.value, partial, true)
        drawPath(partial, color, style = Stroke(width = h / 10, cap = StrokeCap.Round))
        if (progress.value > 0.98f) drawCircle(color, radius = h / 12, center = Offset(0.96f * w, 0.36f * h))
    }
}
