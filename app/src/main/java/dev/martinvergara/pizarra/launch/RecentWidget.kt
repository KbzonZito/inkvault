package dev.martinvergara.pizarra.launch

import dev.martinvergara.pizarra.settings.ThemeMode
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Ink
import dev.martinvergara.pizarra.settings.AppSettings
import androidx.annotation.RequiresApi
import android.os.Build
import android.content.res.ColorStateList
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import dev.martinvergara.pizarra.AppScope
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.SettingsRepository
import dev.martinvergara.pizarra.storage.ContentFiles
import dev.martinvergara.pizarra.storage.splitDrawingName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Home screen widget: a "New drawing" button and the last three drawings opened. */
class RecentWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private val rows = listOf(R.id.widget_recent_1, R.id.widget_recent_2, R.id.widget_recent_3)

        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, RecentWidget::class.java))
            if (ids.isEmpty()) return
            AppScope.scope.launch {
                val settings = SettingsRepository(app).current()
                val recent = settings.recent
                val items = withContext(Dispatchers.IO) {
                    recent.asSequence().mapNotNull { uri ->
                        ContentFiles.displayName(app, uri)?.let { uri to splitDrawingName(it).first }
                    }.take(3).toList()
                }
                val views = RemoteViews(app.packageName, R.layout.widget_recent)
                views.setOnClickPendingIntent(
                    R.id.widget_new,
                    PendingIntent.getActivity(app, 1, Launches.newDrawing(app), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
                rows.forEachIndexed { i, row ->
                    val item = items.getOrNull(i)
                    if (item == null) views.setViewVisibility(row, View.GONE) else {
                        views.setViewVisibility(row, View.VISIBLE)
                        views.setTextViewText(row, item.second)
                        views.setOnClickPendingIntent(
                            row,
                            PendingIntent.getActivity(app, 10 + i, Launches.open(app, item.first), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) paint(views, settings)
                views.setViewVisibility(R.id.widget_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
                manager.updateAppWidget(ids, views)
            }
        }

        /** Paper and ink of the app, for day and night. The wallpaper ink stays with the default blue. */
        @RequiresApi(Build.VERSION_CODES.S)
        private fun paint(views: RemoteViews, s: AppSettings) {
            val day = if (s.themeMode == ThemeMode.Dark) s.nightPaper else s.dayPaper
            val night = if (s.themeMode == ThemeMode.Light) s.dayPaper else s.nightPaper
            fun ink(p: Paper) = (if (s.ink == Ink.System) Ink.Blue else s.ink).let { if (p.night) it.night else it.day }
            fun tint(id: Int, a: Int, b: Int) = views.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(a), ColorStateList.valueOf(b))
            tint(android.R.id.background, day.sheet, night.sheet)
            tint(R.id.widget_new, ink(day), ink(night))
            views.setColorInt(R.id.widget_new, "setTextColor", day.onInk, night.onInk)
            views.setColorInt(R.id.widget_empty, "setTextColor", day.muted, night.muted)
            for (row in rows) views.setColorInt(row, "setTextColor", day.text, night.text)
        }
    }
}
