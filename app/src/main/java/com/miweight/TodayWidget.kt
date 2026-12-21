package com.miweight

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.miweight.data.todayWindow
import com.miweight.ui.widgetModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TodayWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MIDNIGHT, AppWidgetManager.ACTION_APPWIDGET_UPDATE, AppWidgetManager.ACTION_APPWIDGET_ENABLED,
            AppWidgetManager.ACTION_APPWIDGET_DISABLED, AppWidgetManager.ACTION_APPWIDGET_RESTORED ->
                finishAsync { refresh(context.applicationContext as MiWeightApplication) }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val MIDNIGHT = "com.miweight.WIDGET_DATE"
        private val lock = Mutex()

        internal suspend fun refresh(app: MiWeightApplication) = lock.withLock {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, TodayWidget::class.java))
            val alarms = checkNotNull(app.getSystemService(AlarmManager::class.java))
            val intent = Intent(app, TodayWidget::class.java).setAction(MIDNIGHT)
            if (ids.isEmpty()) {
                PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                    ?.let { alarms.cancel(it); it.cancel() }
                return@withLock
            }
            val zone = ZoneId.systemDefault()
            val window = todayWindow(Instant.now(), zone)
            val next = window.date.plusDays(1).atStartOfDay(zone).toInstant()
            alarms.set(AlarmManager.RTC, next.toEpochMilli(),
                PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            val model = widgetModel(window.date, app.hasReading(window))
            val view = RemoteViews(app.packageName, R.layout.widget_today).apply {
                setTextViewText(R.id.widget_date, model.date)
                setTextViewText(R.id.widget_status, model.label)
                setContentDescription(R.id.widget_root, "${model.date}，${model.label}，打开轻衡")
                setOnClickPendingIntent(R.id.widget_root, openToday(app))
            }
            manager.updateAppWidget(ids, view)
        }
    }
}
