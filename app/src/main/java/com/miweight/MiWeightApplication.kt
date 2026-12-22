package com.miweight

import android.app.Application
import com.miweight.ble.ScaleRepository
import com.miweight.data.AppDatabase
import com.miweight.data.ProfileStore
import com.miweight.data.RECOVERY_BLOCKED_MESSAGE
import com.miweight.data.CLEANUP_BLOCKED_MESSAGE
import com.miweight.data.RestoreJournal
import com.miweight.data.Snapshots
import com.miweight.data.StartupPhase
import com.miweight.data.purgeExpiredExports
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.miweight.data.TodayWindow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MiWeightApplication : Application() {
    lateinit var repository: ScaleRepository
        private set
    lateinit var profileStore: ProfileStore
        private set
    internal val startup = MutableStateFlow<StartupPhase>(StartupPhase.Checking)

    internal val reminders by lazy { Reminders(this) }
    private val widgetUpdates = Channel<Unit>(Channel.CONFLATED)
    internal fun updateWidget() { widgetUpdates.trySend(Unit) }

    internal suspend fun hasReading(window: TodayWindow, member: Long? = null): Boolean? = try {
        withTimeoutOrNull(4_000) {
            if (startup.first { it !is StartupPhase.Checking } == StartupPhase.Ready) repository.hasReading(window, member)
            else null
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }

    private lateinit var snapshots: Snapshots
    private lateinit var journal: RestoreJournal
    private var database: AppDatabase? = null
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gate = Mutex()
    @Volatile private var foreground = false

    override fun onCreate() {
        super.onCreate()
        profileStore = ProfileStore(this)
        snapshots = Snapshots(noBackupFilesDir.resolve("snapshots"))
        journal = RestoreJournal(noBackupFilesDir.resolve("restore"))
        appScope.launch(Dispatchers.IO) {
            for (update in widgetUpdates) {
                delay(250)
                widgetUpdates.tryReceive()
                try {
                    TodayWidget.refresh(this@MiWeightApplication)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // A removed widget must never interfere with measurement writes.
                }
            }
        }
        appScope.launch { inspectStartup() }
    }

    fun onActivityForeground() {
        foreground = true
        appScope.launch(Dispatchers.IO) {
            try {
                reminders.rearm()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // The reminder screen can still read or replace the local plan.
            }
        }
        updateWidget()
        if (startup.value is StartupPhase.Ready && ::repository.isInitialized) repository.onAppForeground()
    }

    fun onActivityBackground() {
        foreground = false
        if (::repository.isInitialized) repository.onAppBackground()
    }

    internal fun retryRecovery() {
        if (startup.value is StartupPhase.Checking) return
        startup.value = StartupPhase.Checking
        appScope.launch { inspectStartup() }
    }

    internal suspend fun enterRecoveryBlock() {
        val blocked = withContext(Dispatchers.IO) {
            val reason = if (journal.needsCleanup() && !journal.inspect().pending) CLEANUP_BLOCKED_MESSAGE
                else RECOVERY_BLOCKED_MESSAGE
            StartupPhase.Blocked(reason, snapshots.list().map { it.name })
        }
        startup.value = blocked
        updateWidget()
    }

    private suspend fun inspectStartup() {
        gate.withLock {
            // Construct the repository without starting the scanner, collectors or recalculation.
            ensureRepository()
            try {
                withContext(Dispatchers.IO) {
                    repository.recoverStorage()
                    purgeExpiredExports(File(cacheDir, "exports"), System.currentTimeMillis())
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                enterRecoveryBlock()
                return
            }
            repository.arm()
            startup.value = StartupPhase.Ready
            if (foreground) updateWidget()
            if (foreground) repository.onAppForeground()
        }
    }

    private fun openDatabase(): AppDatabase =
        database ?: AppDatabase.create(this, profileStore, snapshots, journal).also { database = it }

    private fun ensureRepository() {
        if (::repository.isInitialized) return
        repository = ScaleRepository(this, openDatabase(), snapshots, journal)
    }
}
