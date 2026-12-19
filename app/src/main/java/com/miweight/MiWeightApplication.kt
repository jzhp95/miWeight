package com.miweight

import android.app.Application
import com.miweight.ble.ScaleRepository
import com.miweight.data.AppDatabase
import com.miweight.data.ProfileStore
import com.miweight.data.RECOVERY_BLOCKED_MESSAGE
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MiWeightApplication : Application() {
    lateinit var repository: ScaleRepository
        private set
    lateinit var profileStore: ProfileStore
        private set
    internal val startup = MutableStateFlow<StartupPhase>(StartupPhase.Checking)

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
        appScope.launch { inspectStartup() }
    }

    fun onActivityForeground() {
        foreground = true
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
        val names = withContext(Dispatchers.IO) { snapshots.list().map { it.name } }
        startup.value = StartupPhase.Blocked(RECOVERY_BLOCKED_MESSAGE, names)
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
            if (foreground) repository.onAppForeground()
        }
    }

    private fun openDatabase(): AppDatabase =
        database ?: AppDatabase.create(this, profileStore, snapshots).also { database = it }

    private fun ensureRepository() {
        if (::repository.isInitialized) return
        repository = ScaleRepository(this, openDatabase(), profileStore, snapshots, journal)
    }
}
