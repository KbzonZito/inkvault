package dev.martinvergara.pizarra.launch

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.storage.DrawingRef

/** Long-press the app icon: the last opened drawing and the pinned ones and a new drawing. */
object Shortcuts {
    fun update(context: Context, recent: List<String>, pinned: Set<String>, drawings: List<DrawingRef>) {
        try {
            val byUri = drawings.associateBy { it.uri }
            val picks = (recent.take(1) + pinned.filter { it != recent.firstOrNull() }).mapNotNull { byUri[it] }.distinctBy { it.uri }
            val max = (ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) - 1).coerceIn(0, 3)
            val list = picks.take(max).mapIndexed { i, ref ->
                ShortcutInfoCompat.Builder(context, "drawing-${ref.uri.hashCode()}")
                    .setShortLabel(ref.name.take(24))
                    .setLongLabel(ref.name)
                    .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_drawing))
                    .setIntent(Launches.open(context, ref.uri))
                    .setRank(i + 1)
                    .build()
            }
            val new = ShortcutInfoCompat.Builder(context, "new_drawing")
                .setShortLabel(context.getString(R.string.gallery_new_drawing))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_drawing))
                .setIntent(Launches.newDrawing(context))
                .setRank(0)
                .build()
            ShortcutManagerCompat.setDynamicShortcuts(context, listOf(new) + list)
        } catch (_: Exception) {
            // Shortcuts are a convenience; never let them break the gallery
        }
    }
}
