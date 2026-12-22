package com.miweight

import android.Manifest
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.net.toUri
import com.miweight.data.*
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FIRE = "com.miweight.REMIND"
private const val CHANNEL = "weigh_reminders"
private const val NOTICE = 260

internal fun BroadcastReceiver.finishAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            withTimeoutOrNull(8_000) { block() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // No private payloads in logs. The next foreground start reconciles alarms.
        } finally {
            pending.finish()
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MiWeightApplication
        when (intent.action) {
            FIRE -> {
                val generation = intent.data?.schemeSpecificPart?.toLongOrNull() ?: return
                if (!intent.hasExtra("due")) return
                val due = Instant.ofEpochMilli(intent.getLongExtra("due", 0))
                finishAsync { app.reminders.receive(generation, due) }
            }
            // Do not replace a delayed 00:00 reminder at the date boundary.
            Intent.ACTION_DATE_CHANGED -> finishAsync { TodayWidget.refresh(app) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> finishAsync {
                try {
                    app.reminders.rearm()
                } finally {
                    TodayWidget.refresh(app)
                }
            }
        }
    }
}

internal class Reminders(private val app: MiWeightApplication) {
    private val store = ReminderStore(app)
    private val lock = Mutex()
    private val alarms = checkNotNull(app.getSystemService(AlarmManager::class.java))
    private val notifications = checkNotNull(app.getSystemService(NotificationManager::class.java))

    fun permitted(): Boolean = (Build.VERSION.SDK_INT < 33 ||
        app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun alarm(generation: Long, due: Instant?): PendingIntent? {
        val intent = Intent(app, ReminderReceiver::class.java).setAction(FIRE)
            .setData("miweight-reminder:$generation".toUri())
        if (due != null) intent.putExtra("due", due.toEpochMilli())
        val flags = if (due == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(app, 0, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun cancel(generation: Long) {
        alarm(generation, null)?.let { alarms.cancel(it); it.cancel() }
    }

    private fun schedule(generation: Long, due: Instant) {
        alarms.set(AlarmManager.RTC_WAKEUP, due.toEpochMilli(), requireNotNull(alarm(generation, due)))
    }

    suspend fun read() = lock.withLock { store.read() }

    suspend fun cancelFor(member: Long?) = lock.withLock {
        val old = store.read()
        if (member != null && old.memberId != member) return@withLock
        store.write(ReminderState(generation = old.generation + 1))
        cancel(old.generation)
        notifications.cancel(NOTICE)
    }

    suspend fun save(plan: ReminderSchedule?, opened: MemberScope) = lock.withLock {
        opened.checkCurrent(app.repository.selection.value)
        val old = store.read()
        require(plan != null || old.memberId == opened.id) { "提醒归属已变化" }
        val next = old.replace(plan, opened.id)
        if (plan != null) {
            if (!permitted()) throw SecurityException()
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, "称重提醒", NotificationManager.IMPORTANCE_DEFAULT),
            )
            if (!permitted()) throw SecurityException()
            schedule(next.generation, nextOccurrence(plan, Instant.now(), ZoneId.systemDefault()))
        }
        // The receiver checks the persisted generation under this same mutex.
        // Keep the prior alarm valid until the replacement is durable.
        withContext(NonCancellable) {
            try {
                store.write(next)
            } catch (failure: Exception) {
                cancel(next.generation)
                throw failure
            }
            cancel(old.generation)
            notifications.cancel(NOTICE)
        }
        next
    }

    suspend fun rearm() = lock.withLock {
        val state = store.read()
        val plan = state.plan ?: return@withLock
        schedule(state.generation, nextOccurrence(plan, Instant.now(), ZoneId.systemDefault()))
    }

    suspend fun receive(token: Long, due: Instant) {
        // Never wait for storage with the reminder lock held. Restore takes
        // the storage gate first, then invalidates this alarm generation.
        val candidate = read()
        if (candidate.generation != token || candidate.plan == null) return
        val zone = ZoneId.systemDefault()
        val window = todayWindow(Instant.now(), zone)
        val recorded = app.hasReading(window, candidate.memberId)
        lock.withLock {
            val state = store.read()
            val now = Instant.now()
            deliverReminder(state, token, due, now, zone,
                schedule = { schedule(token, it) },
                recorded = { recorded.takeIf { now.atZone(zone).toLocalDate() == window.date } },
                mark = { store.write(state.copy(handled = it)) },
                notify = {
                    if (permitted() && zone == ZoneId.systemDefault() &&
                        now.atZone(zone).toLocalDate() == Instant.now().atZone(zone).toLocalDate()) post()
                },
            )
        }
    }

    private fun post() {
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val notification = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle("轻衡")
            .setContentText("记得记录今天的体重")
            .setContentIntent(openToday(app))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        notifications.notify(NOTICE, notification)
    }
}
