package dev.martinvergara.pizarra.launch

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
                val recent = SettingsRepository(app).current().recent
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
                views.setViewVisibility(R.id.widget_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
                manager.updateAppWidget(ids, views)
            }
        }
    }
}
