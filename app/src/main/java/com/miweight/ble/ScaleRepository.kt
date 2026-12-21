package com.miweight.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.miweight.data.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.NonCancellable
import com.miweight.protocol.BodyComposition
import com.miweight.protocol.BodyMetrics
import com.miweight.protocol.ScaleFrame
import com.miweight.protocol.ScaleParser
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ListenStatus(
    val listening: Boolean = false,
    val bluetoothOn: Boolean = false,
    val message: String = "轻踩秤面唤醒，再开始记录",
)

data class SyncStatus(
    val running: Boolean = false,
    val message: String = "",
)

data class LiveReading(
    val weightKg: Double,
    val weightNative: Double,
    val unitLabel: String,
    val stable: Boolean,
    val steppedOff: Boolean,
    val impedance: Int?,
    val waitingForImpedance: Boolean = false,
    val saved: Boolean,
    val duplicate: Boolean,
    val timeValid: Boolean,
    val deviceName: String,
    val source: String,
    val measuredAt: Long?,
    val metrics: BodyComposition?,
)

data class SavedMeasurement(
    val id: Long,
    val weightKg: Double,
)

enum class WeighPhase { Live, Done }

data class WeighSession(
    val phase: WeighPhase,
    val weightKg: Double,
    val stable: Boolean,
    val waitingForImpedance: Boolean,
    val impedance: Int?,
    val metrics: BodyComposition?,
    val savedId: Long?,
    val duplicate: Boolean,
    val token: Int,
    val saveError: String? = null,
    val invalidImpedance: Boolean = false,
    val pendingAssignment: Boolean = false,
)

class ScaleRepository internal constructor(
    private val app: Context,
    private val db: AppDatabase,
    internal val snapshots: Snapshots,
    private val journal: RestoreJournal,
) {
    private val dao = db.measurementDao()
    private val goalsDao = db.goalDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val metricsLock = StorageGate()
    private val capacity = ArchiveCapacity()
    private val restore = RestoreCoordinator(journal, ::writeAndVerify)
    private val main = Handler(Looper.getMainLooper())
    private data class Queued(val ticket: Long, val event: Event, val attempt: Long? = null)
    private val events = Channel<Queued>(Channel.UNLIMITED)
    private fun enqueue(event: Event, ticket: Long = metricsLock.generation) {
        if (!recoveryBlocked && ticket == metricsLock.generation) events.trySend(Queued(ticket, event))
        else if (event is Event.HistoryReady) event.onStored(false)
    }
    private val devices = LinkedHashMap<String, ScaleDevice>()
    private val logLines = ArrayDeque<String>()
    private val logClock = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val _status = MutableStateFlow(ListenStatus())
    private val _sync = MutableStateFlow(SyncStatus())
    private val _live = MutableStateFlow<LiveReading?>(null)
    private val _session = MutableStateFlow<WeighSession?>(null)
    private val _deviceList = MutableStateFlow<List<ScaleDevice>>(emptyList())
    private val _info = MutableStateFlow<DeviceInfo?>(null)
    private val _logs = MutableStateFlow<List<String>>(emptyList())
    private val _saved = MutableSharedFlow<SavedMeasurement>(extraBufferCapacity = 16)

    val status: StateFlow<ListenStatus> = _status
    val sync: StateFlow<SyncStatus> = _sync
    val live: StateFlow<LiveReading?> = _live
    val weighSession: StateFlow<WeighSession?> = _session
    val deviceList: StateFlow<List<ScaleDevice>> = _deviceList
    val deviceInfo: StateFlow<DeviceInfo?> = _info
    val logs: StateFlow<List<String>> = _logs
    val saved: SharedFlow<SavedMeasurement> = _saved.asSharedFlow()
    private val memberDao = db.memberDao()
    private val selected = MutableStateFlow(MemberScope(OWNER, 0))
    internal val selection: StateFlow<MemberScope> = selected
    internal val members = memberDao.observe()
    internal val pending = dao.pending()
    internal val pendingCount = dao.pendingCount()

    val history get() = selection.scoped(emptyList(), dao::observeAll)
    val recent get() = selection.scoped(emptyList(), dao::observeRecent)
    val goals get() = selection.scoped(null, goalsDao::observe)
    val profile get() = selection.scoped<UserProfile?>(null) { id -> memberDao.observeActive(id).map { it?.profile } }
    val trash get() = selection.scoped(emptyList(), dao::observeTrash)
    fun observePair(left: Long, right: Long) = selection.scoped(emptyList()) { dao.observePair(it, left, right) }
    fun observe(id: Long) = selection.scoped<MeasurementEntity?>(null) { dao.observe(it, id) }

    private var inForeground = false
    private var armed = false
    private val recoveryBlocked get() = metricsLock.blocked
    private var listenRequested = false
    private var syncing = false
    private val deviceStore = DeviceStore(app)
    private val choice = MutableStateFlow(DeviceChoice())
    internal val deviceChoice: StateFlow<DeviceChoice> = choice
    private var broadcastEpoch = 0L
    private var weighingAddress: String? = null
    private var processingLive = false
    private val connection = DeviceSession()
    private var ledger = SyncLedger()
    private val currentResult = MutableStateFlow<SyncSummary?>(null)
    internal val syncResult: StateFlow<SyncSummary?> = currentResult
    private val target = MutableStateFlow<ScaleDevice?>(null)
    internal val syncTarget: StateFlow<ScaleDevice?> = target
    private var reconnectJob: Job? = null
    private var reconnects = 0
    private var cancelled = false
    private var scanFailures = 0
    private var scanCallback: ScanCallback? = null
    private var session: ScaleSession? = null
    private var restartJob: Job? = null
    private var deviceExpiryJob: Job? = null
    private var pendingJob: Job? = null
    private var pendingWeightOnly: PendingFrame? = null
    private var completedWeighing: CompletedWeighing? = null
    private var sessionToken = 0
    private var ignoreUntilOff = false
    private var watchdog: Job? = null
    private var ignoreJob: Job? = null

    private class PendingFrame(
        var frame: ScaleFrame,
        val source: String,
        val device: ScaleDevice,
        val receivedAt: Long,
    )

    private fun sessionListener(ticket: Long, token: Long, device: ScaleDevice) = object : ScaleSession.Listener {
        private fun send(event: Event) {
            if (!connection.accepts(token, device.address) || recoveryBlocked || ticket != metricsLock.generation ||
                (cancelled && event !is Event.SyncEnded)) {
                if (event is Event.HistoryReady) event.onStored(false)
                return
            }
            if (event is Event.Frame && event.counted) {
                ledger.receive()
                updateProgress()
            }
            events.trySend(Queued(ticket, event, token))
        }

        override fun onLog(message: String) {
            send(Event.Log(message))
        }

        override fun onFrame(frame: ScaleFrame, source: String, counted: Boolean) {
            send(Event.Frame(frame, source, device, counted && source == MeasureSource.HISTORY))
        }

        override fun onInfo(info: DeviceInfo) {
            send(Event.Info(info))
        }

        override fun onProgress(message: String) {
            send(Event.Progress(message))
        }

        override fun onHistoryReady(onStored: (Boolean) -> Unit) {
            send(Event.HistoryReady(onStored))
        }

        override fun onFinished(message: String) {
            send(Event.SyncEnded(true, message))
        }

        override fun onCount(count: Int) {
            send(Event.Count(count))
        }

        override fun onFailed(message: String, retryable: Boolean) {
            send(Event.SyncEnded(false, message, retryable))
        }
    }

    private fun activeScale() = weighingAddress.takeIf {
        pendingWeightOnly != null || _session.value?.phase == WeighPhase.Live || ignoreUntilOff
    }

    private fun routeBusy() = syncing || processingLive || activeScale() != null

    private fun acceptsScale(address: String) = acceptsBroadcast(
        choice.value.preferred, activeScale(), devices.values, address, SystemClock.elapsedRealtime(),
    )

    fun loadChoice() {
        if (choice.value.busy || choice.value.loaded) return
        changeChoice(null, loading = true)
    }

    fun prefer(address: String?) {
        if (!choice.value.loaded || choice.value.busy) return
        if (routeBusy()) {
            choice.update { it.copy(error = "请等待称重结束或先停止同步") }
            return
        }
        if (address != null && normalAddress(address) == null) return
        changeChoice(address?.let(::normalAddress), loading = false)
    }

    private fun changeChoice(address: String?, loading: Boolean) {
        choice.update { it.copy(busy = true, error = null) }
        broadcastEpoch++
        scope.launch {
            try {
                val selected = if (loading) deviceStore.read()?.let { requireNotNull(normalAddress(it)) }
                else { deviceStore.save(address); address }
                choice.value = DeviceChoice(selected, loaded = true)
                publishNearbyDevices()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                choice.update { it.copy(busy = false, error = "常用秤设置读写失败，请重试") }
            }
        }
    }

    fun arm() {
        if (armed || recoveryBlocked) return
        armed = true
        loadChoice()
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
                val on = radioEnabled()
                if (!on) {
                    cancelSync()
                    restartJob?.cancel()
                    main.post {
                        stopScanInternal()
                        devices.clear()
                        publishNearbyDevices()
                    }
                } else if (listenRequested) {
                    startListening()
                }
                _status.update { it.copy(listening = on && it.listening, bluetoothOn = on, message = if (on) it.message else "蓝牙已关闭") }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            // The Bluetooth framework broadcasts from a privileged UID outside the system process.
            app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            app.registerReceiver(receiver, filter)
        }
        _status.update { it.copy(bluetoothOn = radioEnabled()) }
        scope.launch {
            for ((ticket, event, attempt) in events) {
                if (recoveryBlocked || ticket != metricsLock.generation ||
                    (attempt != null && !connection.accepts(attempt, target.value?.address.orEmpty()))) {
                    if (event is Event.HistoryReady) event.onStored(false)
                    continue
                }
                try {
                    handle(event)
                } catch (_: StaleOperation) {
                    continue
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    appendLog("处理称重记录失败")
                }
            }
        }
    }

    internal suspend fun hasReading(window: TodayWindow, member: Long?): Boolean? = metricsLock.withLock {
        if (member == null && memberDao.hasFamily()) return@withLock null
        val id = member ?: OWNER
        if (memberDao.get(id)?.let { it.archivedAt == null } != true) return@withLock null
        dao.hasReading(id, window.start, window.through)
    }

    private suspend fun activeMember(id: Long) = requireNotNull(memberDao.get(id)?.takeIf { it.archivedAt == null }) {
        "成员不可用，请重新选择"
    }

    private suspend fun profileFor(id: Long?) = if (id == null) UserProfile() else
        requireNotNull(memberDao.get(id)).profile

    private suspend fun changeSelection(id: Long) = withContext(NonCancellable) {
        deviceStore.selectMember(id)
        withContext(Dispatchers.Main.immediate) {
            _live.value = null
            _session.value = null
            completedWeighing = null
            broadcastEpoch++
            selected.value = MemberScope(id, selected.value.revision + 1)
        }
    }

    internal suspend fun switchMember(opened: MemberScope, id: Long) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        require(!routeBusy()) { "请等待称重或同步完成" }
        activeMember(id)
        changeSelection(id)
    }

    internal suspend fun saveMember(opened: MemberScope, original: MemberEntity?, raw: String) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        require(!routeBusy()) { "请等待称重或同步完成" }
        val before = currentArchive()
        val list = before.members.map { it.member }
        val name = memberName(raw, list.filterNot { it.id == original?.id })
        require(original == null || original in list) { "成员已变化，请重试" }
        capacity.invalidate()
        db.withTransaction {
            if (original == null) memberDao.insert(MemberEntity(0, name))
            else memberDao.update(original.copy(displayName = name))
            ArchiveUsage(currentArchive()).checked()
        }
        refreshWidget()
    }

    internal suspend fun toggleArchive(opened: MemberScope, member: MemberEntity) = withContext(NonCancellable + Dispatchers.IO) {
        metricsLock.withLock {
            opened.checkCurrent(selected.value)
            require(!routeBusy()) { "请等待称重或同步完成" }
            require(memberDao.get(member.id) == member) { "成员已变化，请重试" }
            val updated = member.archiveAt(if (member.archivedAt == null) System.currentTimeMillis() else null)
            val before = currentArchive()
            val after = before.copy(members = before.members.map { if (it.member == member) it.copy(member = updated) else it })
            withContext(Dispatchers.IO) {
                ArchiveUsage(after).checked()
                snapshots.save(before, "成员归档前")
            }
            capacity.invalidate()
            memberDao.update(updated)
            if (member.id == opened.id) changeSelection(OWNER)
            refreshWidget()
        }
        // The receiver holds its own lock while querying Room, so release the storage gate first.
        if (member.archivedAt == null) (app as com.miweight.MiWeightApplication).reminders.cancelFor(member.id)
    }

    internal suspend fun suggestion(row: MeasurementEntity): Long? = metricsLock.withLock {
        val now = System.currentTimeMillis()
        val active = memberDao.all().filter { it.archivedAt == null }
        val rows = dao.samples(now - 30L * 86400000, now)
        withContext(Dispatchers.Default) { suggestMember(row.weightKg, active, rows, now) }
    }

    internal suspend fun assign(opened: MemberScope, row: MeasurementEntity, target: MemberEntity) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        require(row.memberId == null || row.memberId == opened.id) { "无法访问此记录" }
        require(activeMember(target.id) == target) { "成员资料已变化，请重新确认" }
        val updated = assignReading(row, row.memberId, target)
        val before = currentArchive()
        require(row in before.rows) { "记录已变化，请刷新" }
        withContext(Dispatchers.IO) {
            ArchiveUsage(before).afterEdit(row, updated)
            snapshots.save(before, "分配前")
        }
        capacity.invalidate()
        db.withTransaction {
            require(dao.assigned(row.id, row.memberId) == row) { "记录已分配或已变化" }
            dao.update(listOf(updated))
        }
        refreshWidget()
    }

    private fun refreshWidget() = (app as com.miweight.MiWeightApplication).updateWidget()

    internal suspend fun delete(opened: MemberScope, id: Long) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        val deletedAt = System.currentTimeMillis()
        val row = requireNotNull(dao.byId(opened.id, id)) { "记录已变化，请重新打开" }
        withContext(Dispatchers.IO) { capacity.measure(::currentArchive).checkTrash(row, deletedAt) }
        capacity.invalidate()
        check(dao.trash(opened.id, id, deletedAt) == 1)
        refreshWidget()
    }

    internal suspend fun restoreRow(opened: MemberScope, id: Long) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        capacity.invalidate()
        check(dao.restore(opened.id, id) == 1)
        refreshWidget()
    }

    internal suspend fun purge(opened: MemberScope, id: Long) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        capacity.invalidate()
        check(dao.purge(opened.id, id) == 1)
    }

    private suspend fun currentArchive(): Archive {
        val goals = goalsDao.all().associateBy { it.id }
        val family = memberDao.all().map { FamilyMember(it, goals[it.id]) }
        val owner = family.single { it.member.id == OWNER }
        return Archive(owner.member.profile, dao.archiveRows(), owner.goal, FAMILY_VERSION, family)
    }

    private suspend fun insertChecked(entity: MeasurementEntity): Long = withContext(Dispatchers.IO) {
        if (dao.findIdByDedupKey(entity.dedupKey) != null) return@withContext -1L
        capacity.insert(entity, ::currentArchive, dao::insert).also { if (it > 0) refreshWidget() }
    }

    internal suspend fun archive(opened: MemberScope) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        currentArchive()
    }

    internal suspend fun applyImport(opened: MemberScope, plan: ImportPlan, replace: Boolean) = withContext(Dispatchers.IO + NonCancellable) {
        metricsLock.withLock {
            opened.checkCurrent(selected.value)
            require(!replace || !routeBusy()) { "请等待称重或同步完成" }
            require(replace || plan.backup?.format != FAMILY_VERSION) { "家庭备份仅支持完整恢复" }
            if (!replace) {
                activeMember(plan.target)
                require(plan.additions.all { it.memberId == plan.target }) { "记录归属不一致" }
            }
            if (recoveryBlocked) throw IllegalArgumentException("恢复尚未完成，请先重试恢复原数据")
            val before = currentArchive()
            require(before == plan.original) { "记录或资料已变化，请重新预览" }
            if (!replace && plan.additions.isEmpty()) return@withLock
            val backup = if (replace) requireNotNull(plan.backup) { "缺少完整备份" } else null
            backup?.profile?.validateForSave()
            val merged = if (backup != null) backup else before.copy(rows = before.rows + plan.additions)
            val gate = capacityDecision(
                existing = before.rows.size,
                additions = plan.additions.size,
                encodedBytes = if (backup == null) ArchiveCodec.encodedSize(before) + plan.additions.sumOf { ArchiveCodec.rowSize(it, true) }
                    else ArchiveCodec.encodedSize(backup),
                replace = replace,
                replacementRows = merged.rows.size,
            )
            if (!gate.write) {
                if (gate.reason != null) throw IllegalArgumentException(gate.reason)
                return@withLock
            }
            capacity.invalidate()
            if (backup == null) {
                snapshots.save(before, "合并前")
                withContext(NonCancellable) {
                    db.withTransaction { dao.insertAll(plan.additions) }
                    refreshWidget()
                }
                return@withLock
            }
            val recalculate = false
            snapshots.save(before, "恢复前")
            restore.replace(before, recalculate, backup) {
                metricsLock.block()
                withContext(Dispatchers.Main.immediate) {
                    (app as com.miweight.MiWeightApplication).enterRecoveryBlock()
                    pendingJob?.cancel()
                    pendingWeightOnly = null
                    completedWeighing = null
                    _session.value = null
                    _live.value = null
                    stopListening()
                    if (syncing) {
                        session?.close()
                        reconnectJob?.cancel()
                        while (ledger.progress.pending > 0) ledger.resolve(Outcome.Failed)
                        finishSync(false, "恢复期间停止同步")
                    }
                }
            }
            changeSelection(OWNER)
            refreshWidget()
        }
        if (replace) (app as com.miweight.MiWeightApplication).reminders.cancelFor(null)
    }

    internal suspend fun recoverStorage() = metricsLock.recover { required ->
        val result = restore.recover(required)
        val id = try {
            deviceStore.selectedMember()
        } catch (_: java.io.IOException) {
            OWNER
        }
        val member = memberDao.get(id)?.takeIf { it.archivedAt == null } ?: activeMember(OWNER)
        selected.value = MemberScope(member.id, selected.value.revision)
        result
    }

    private suspend fun writeAndVerify(archive: Archive, recalculate: Boolean) {
        val family = archive.asFamily()
        family.validateFamily()
        val rows = if (recalculate) {
            val profiles = family.members.associate { it.member.id to it.member.profile }
            family.rows.map { MeasurementMapper.applyMetrics(it, profiles[it.memberId] ?: UserProfile()) }
        } else family.rows
        capacity.invalidate()
        db.withTransaction {
            dao.clearForRestore()
            goalsDao.clearForRestore()
            memberDao.clearForRestore()
            family.members.forEach { (member, goal) ->
                memberDao.insert(member)
                if (goal != null) goalsDao.upsert(goal)
            }
            if (rows.isNotEmpty()) dao.insertAll(rows)
            val stored = currentArchive()
            check(stored.rows == rows.sortedBy { it.id }) { "记录校验失败" }
            check(stored.members == family.members.sortedBy { it.member.id }) { "成员资料或目标校验失败" }
        }
    }

    internal suspend fun saveGoal(
        opened: MemberScope,
        proposed: Goal,
        confirmed: ConfirmedReading?,
        baseline: Goal?,
    ) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        val existing = goalsDao.current(opened.id)
        val now = Instant.now()
        val latest = dao.latestOnOrBefore(opened.id, now.toEpochMilli())
        val resolved = resolveGoalWrite(
            existing,
            proposed,
            latest,
            now,
            ZoneId.systemDefault(),
            confirmed,
            baseline,
        )
        capacity.replaceGoal(existing, resolved, ::currentArchive) {
            goalsDao.upsert(resolved.copy(id = opened.id))
        }
    }

    internal suspend fun endGoal(opened: MemberScope, confirmed: Boolean) = metricsLock.withLock {
        opened.checkCurrent(selected.value)
        val current = goalsDao.current(opened.id)
        val (remaining, _) = finishGoal(confirmed, current, emptyList())
        if (confirmed) {
            check(remaining == null)
            capacity.replaceGoal(current, null, ::currentArchive) {
                goalsDao.clear(opened.id)
            }
        }
    }

    internal suspend fun edit(
        opened: MemberScope,
        original: MeasurementEntity,
        entry: ManualMeasurement?,
        note: String?,
        tagsMask: Int = original.tagsMask,
    ) = metricsLock.withLock {
            opened.checkCurrent(selected.value)
            require(dao.byId(opened.id, original.id) == original && original.deletedAt == null) { "记录已变化，请重新打开" }
            if (entry != null) {
                val conflict = manualConflict(opened.id, entry)
                require(conflict == null || conflict == original.id) { "同一时间已有相同记录，请检查回收站和历史记录" }
            }
            val replacement = original.applyingEdit(entry, profileFor(opened.id), note, tagsMask)
                .let { if (entry == null) it else it.forMember(opened.id) }
            withContext(Dispatchers.IO) {
                capacity.measure(::currentArchive).afterEdit(original, replacement)
            }
            capacity.invalidate()
            dao.update(listOf(replacement))
            refreshWidget()
        }

    private suspend fun manualConflict(id: Long, entry: ManualMeasurement): Long? =
        dao.findIdByDedupKey("member|$id|${entry.dedupKey}") ?:
            if (id == OWNER) dao.findIdByDedupKey(entry.dedupKey) else null

    internal suspend fun addManualMeasurement(opened: MemberScope, entry: ManualMeasurement, note: String?, tagsMask: Int = 0): Long =
        metricsLock.withLock {
        opened.checkCurrent(selected.value)
        require(manualConflict(opened.id, entry) == null) { "该记录已存在，请检查历史记录或回收站" }
        val profile = activeMember(opened.id).profile
        val entity = MeasurementMapper.toManualEntity(entry, profile, System.currentTimeMillis())
            .copy(note = note, tagsMask = RecordTags.checked(tagsMask)).forMember(opened.id)
        val id = insertChecked(entity)
        require(id > 0) { "该记录已存在，请检查历史记录或回收站" }
        id
    }

    internal suspend fun saveProfile(opened: MemberScope, profile: UserProfile) {
        profile.validateForSave()
        metricsLock.withLock {
            opened.checkCurrent(selected.value)
            val member = activeMember(opened.id)
            if (member.profile == profile) return@withLock
            val before = currentArchive()
            val updatedMember = member.withProfile(profile)
            val updated = withContext(Dispatchers.Default) {
                val rows = before.rows.map { if (it.memberId == member.id) MeasurementMapper.applyMetrics(it, profile) else it }
                val after = before.copy(
                    rows = rows, profile = if (member.id == OWNER) profile else before.profile,
                    members = before.members.map { if (it.member.id == member.id) it.copy(member = updatedMember) else it },
                )
                ArchiveUsage(after).checked()
                rows.filter { it.memberId == member.id }
            }
            withContext(Dispatchers.IO) { snapshots.save(before, "资料更新前") }
            capacity.invalidate()
            db.withTransaction {
                memberDao.update(updatedMember)
                if (updated.isNotEmpty()) dao.update(updated)
            }
        }
    }

    internal suspend fun exportCsv(
        opened: MemberScope,
        scope: CsvScope,
        confirmed: List<MeasurementEntity>,
        select: (List<MeasurementEntity>) -> List<MeasurementEntity>,
    ): File = withContext(Dispatchers.IO) {
        val rows = metricsLock.withLock {
            opened.checkCurrent(selected.value)
            select(dao.allChronological(opened.id).asReversed()).also { opened.checkExport(it) }
        }
        val csv = verifiedExport(confirmed, rows, scope)
        val dir = File(app.cacheDir, "exports").apply { mkdirs() }
        val file = File.createTempFile("miweight-", ".csv", dir)
        try {
            file.writeText(csv, Charsets.UTF_8)
            file
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    fun onAppForeground() {
        if (!armed || recoveryBlocked) return
        inForeground = true
        publishNearbyDevices()
        startListening()
    }

    fun onAppBackground() {
        inForeground = false
        stopListening()
    }

    fun startListening() {
        if (!armed || recoveryBlocked || !inForeground) return
        listenRequested = true
        scanFailures = 0
        if (scanCallback == null) restartJob?.cancel()
        if (!prepareRadio()) {
            val adapter = bluetoothAdapter()
            val waitingForRadio = adapter != null && hasScanPermission() && hasConnectPermission() && !radioEnabled()
            if (!waitingForRadio) listenRequested = false
            return
        }
        ensureScan()
    }

    fun rescan() {
        if (syncing || !inForeground || recoveryBlocked) return
        stopScanInternal()
        startListening()
    }

    fun stopListening() {
        listenRequested = false
        restartJob?.cancel()
        cancelSync()
        main.post { stopScanInternal() }
        _status.value = ListenStatus(
            listening = false,
            bluetoothOn = radioEnabled(),
            message = "已停止监听",
        )
    }

    fun syncHistory(address: String) {
        if (recoveryBlocked || syncing || !inForeground || choice.value.busy || !choice.value.loaded) return
        if (routeBusy()) {
            choice.update { it.copy(error = "请等待本次称重结束后重试") }
            return
        }
        choice.update { it.copy(error = null) }
        if (!prepareRadio()) return
        publishNearbyDevices()
        val known = selectDevice(address, devices.values, SystemClock.elapsedRealtime())
        if (known == null) {
            _sync.value = SyncStatus(false, "秤已离线，请轻踩秤面唤醒后重试")
            return
        }
        syncing = true
        broadcastEpoch++
        ledger = SyncLedger()
        target.value = known
        _info.value = null
        currentResult.value = SyncSummary(SyncPhase.Connecting, ledger.progress)
        cancelled = false
        reconnects = 0
        restartJob?.cancel()
        main.post { stopScanInternal() }
        _sync.value = SyncStatus(true, "正在连接体脂秤")
        connect(known)
    }

    private fun connect(device: ScaleDevice) {
        val adapter = bluetoothAdapter()
        if (!inForeground || cancelled || adapter == null || !radioEnabled() || !hasConnectPermission()) {
            finishSync(false, "同步中断，请检查蓝牙和权限")
            return
        }
        val token = connection.begin(device.address) ?: return
        try {
            val remote = adapter.getRemoteDevice(device.address)
            session = ScaleSession(app, remote, sessionListener(metricsLock.generation, token, device)).also { it.start() }
        } catch (_: SecurityException) {
            finishSync(false, "没有连接权限")
        }
    }

    fun cancelSync() {
        if (!syncing) return
        cancelled = true
        reconnectJob?.cancel()
        if (session == null) finishSync(false, "已停止同步") else session?.close()
    }

    fun dismissWeigh() {
        val phase = _session.value?.phase
        watchdog?.cancel()
        _session.value = null
        if (phase != WeighPhase.Done) {
            ignoreUntilOff = true
            pendingJob?.cancel()
            pendingWeightOnly = null
            armIgnore()
        }
    }

    private suspend fun handle(event: Event) {
        when (event) {
            is Event.Seen -> {
                if (!listenRequested || syncing || !_status.value.bluetoothOn || event.epoch != broadcastEpoch) return
                if (acceptsScale(event.device.address)) acceptLive(event.frame, MeasureSource.BROADCAST, event.device)
            }
            is Event.Count -> {
                ledger.expected(event.count)
                updateProgress()
            }
            is Event.Frame -> {
                if (event.source != MeasureSource.HISTORY) {
                    if (!cancelled && acceptsScale(event.device.address)) {
                        acceptLive(event.frame, event.source, event.device)
                    }
                    return
                }
                val batch = ledger
                var outcome = Outcome.Failed
                try {
                    if (cancelled) return
                    val now = System.currentTimeMillis()
                    val frame = event.frame.atReception(now, fromHistory = true)
                    outcome = if (frame == null || !frame.shouldPersist(true)) Outcome.Invalid
                    else storeFrame(frame, event.source, event.device, now, hold = false)
                } finally {
                    if (syncing && batch === ledger) {
                        if (event.counted) {
                            batch.resolve(outcome)
                            updateProgress()
                        } else if (outcome == Outcome.Failed) {
                            batch.otherWriteFailed()
                        }
                    }
                }
            }
            is Event.WeightTimeout -> {
                if (pendingWeightOnly === event.pending) {
                    appendLog("等待阻抗超时，仅保存体重")
                    processingLive = true
                    try {
                        finishPending(event.pending)
                    } finally {
                        processingLive = false
                    }
                }
            }
            is Event.HistoryReady -> event.onStored(ledger.canAcknowledge(cancelled, inForeground))
            is Event.Info -> _info.value = event.info
            is Event.Progress -> {
                if (!event.message.startsWith("正在连接")) updateProgress()
            }
            is Event.Log -> appendLog(event.message)
            is Event.SyncEnded -> onSyncEnded(event)
        }
    }

    private fun updateProgress() {
        currentResult.value = SyncSummary(SyncPhase.Receiving, ledger.progress)
        _sync.value = SyncStatus(true, "正在同步")
    }

    private suspend fun acceptLive(frame: ScaleFrame, source: String, device: ScaleDevice) {
        val state = choice.value
        if (state.busy || !state.loaded) return
        weighingAddress = device.address
        processingLive = true
        try {
            accept(frame, source, device)
        } finally {
            processingLive = false
        }
    }

    private suspend fun accept(raw: ScaleFrame, source: String, device: ScaleDevice) {
        val receivedAt = System.currentTimeMillis()
        val frame = raw.atReception(receivedAt, fromHistory = false) ?: return
        val persist = frame.shouldPersist(fromHistory = false)
        val showLive = frame.measuredAtMillis?.let { receivedAt - it < 3 * 60_000 } ?: true
        if (!showLive) {
            if (persist && frame.impedance != null) storeFrame(frame, source, device, receivedAt, hold = false)
            return
        }

        if (frame.removed || frame.weightKg < 1.0) {
            pendingWeightOnly?.takeIf { it.device.address == device.address }?.let {
                appendLog("下秤时未收到有效阻抗，仅保存体重")
                finishPending(it)
            }
            if (completedWeighing?.stepOff(device.address, SystemClock.elapsedRealtime()) == true) {
                _live.update { reading -> reading?.copy(steppedOff = true) }
            }
            ignoreUntilOff = false
            ignoreJob?.cancel()
            if (_session.value?.phase == WeighPhase.Live && pendingWeightOnly == null) {
                watchdog?.cancel()
                _session.value = null
            }
            return
        }

        if (ignoreUntilOff) {
            armIgnore()
            return
        }
        val completed = completedWeighing
        val elapsed = SystemClock.elapsedRealtime()
        if (completed != null && completed.continues(device.address, frame, elapsed)) {
            val saved = completed.takeSupplement(device.address, frame, elapsed) ?: return
            supplementImpedance(saved, frame)
            return
        }
        completedWeighing = null

        val pending = pendingWeightOnly
        if (pending != null && pending.device.address != device.address) return
        if (pending != null) {
            if (!persist && kotlin.math.abs(frame.weightKg - pending.frame.weightKg) < 2.0) return
            if (persist && frame.impedance == null && frame.weightRaw == pending.frame.weightRaw && frame.unit == pending.frame.unit) {
                // Keep the invalid reading as evidence without restarting the original timeout.
                if (frame.invalidImpedance && !pending.frame.invalidImpedance &&
                    frame.measuredAtMillis == pending.frame.measuredAtMillis
                ) {
                    pending.frame = frame
                    appendLog("阻抗异常，继续等待有效读数")
                }
                return
            }
        }
        pendingJob?.cancel()
        pendingWeightOnly = null

        if (!persist) {
            _live.value = liveFrom(frame, device, source, saved = false, duplicate = false, metrics = null)
            publishSession(frame, waitingForImpedance = false)
            return
        }
        if (frame.impedance != null) {
            if (pending != null) appendLog("等待期间收到有效阻抗")
            storeFrame(frame, source, device, receivedAt, hold = true)
            return
        }

        appendLog(if (frame.invalidImpedance) "阻抗异常，等待有效读数" else "体重稳定，等待阻抗")
        val waiting = PendingFrame(frame, source, device, receivedAt)
        pendingWeightOnly = waiting
        _live.value = liveFrom(
            frame, device, source,
            saved = false,
            duplicate = false,
            metrics = null,
            waitingForImpedance = true,
        )
        publishSession(frame, waitingForImpedance = true)
        pendingJob = scope.launch {
            delay(IMPEDANCE_WAIT_MS)
            enqueue(Event.WeightTimeout(waiting))
        }
    }

    private suspend fun finishPending(pending: PendingFrame) {
        pendingJob?.cancel()
        pendingWeightOnly = null
        storeFrame(pending.frame, pending.source, pending.device, pending.receivedAt, hold = true)
    }

    // Caller holds metricsLock throughout lookup, capacity check and update.
    private suspend fun updateImpedance(current: MeasurementEntity, updated: MeasurementEntity) {
        withContext(Dispatchers.IO) {
            capacity.measure(::currentArchive).afterEdit(current, updated)
        }
        capacity.invalidate()
        dao.update(listOf(updated))
    }

    private suspend fun supplementImpedance(saved: MeasurementEntity, frame: ScaleFrame) {
        val savedProfile = try {
            metricsLock.withLock {
                // A pending reading may have just been assigned. Verify the physical frame,
                // then recompute with the recipient while keeping its metrics off other screens.
                val current = dao.byPhysicalIdentity(saved.id, saved.dedupKey) ?: return@withLock null
                val profile = profileFor(current.memberId)
                val updated = current.withLateImpedance(saved, frame, profile) ?: return@withLock null
                if (dao.findIdByDedupKey(updated.dedupKey) != null) return@withLock null
                updateImpedance(current, updated)
                if (current.memberId == selected.value.id && saved.memberId == current.memberId) profile else UserProfile()
            }
        } catch (_: ArchiveFull) {
            appendLog("备份容量不足，保留原体重记录")
            return
        } ?: return
        val metrics = metricsFor(savedProfile, saved.measuredAt, saved.weightKg, frame.impedance)
        appendLog("迟到阻抗已补入本次记录")
        _live.update { it?.copy(impedance = frame.impedance, metrics = metrics) }
        _session.update { current ->
            if (current?.savedId != saved.id) current
            else current.copy(impedance = frame.impedance, metrics = metrics, invalidImpedance = false)
        }
    }

    private suspend fun storeFrame(
        frame: ScaleFrame,
        source: String,
        device: ScaleDevice,
        receivedAt: Long,
        hold: Boolean,
    ): Outcome {
        val (profile, entity, id) = try {
            metricsLock.withLock {
                val recipient = if (memberDao.hasFamily()) null else OWNER
                val profile = profileFor(recipient)
                val entity = MeasurementMapper.toEntity(
                    frame = frame,
                    profile = profile,
                    source = source,
                    deviceAddress = device.address,
                    deviceName = device.name,
                    rssi = device.rssi,
                    receivedAt = receivedAt,
                ).copy(memberId = recipient)
                // History and older broadcasts bypass the in-memory session. Use the
                // scale clock only, never merge different weighings by phone time.
                val prior = if (entity.scaleTimeValid) {
                    val prefix = frame.measurementPrefix(device.address, receivedAt)
                    dao.byScaleReading(prefix, prefix + ":", device.address, frame.weightRaw, frame.unit.name)
                } else null
                when {
                    prior == null -> Triple(profile, entity, insertChecked(entity))
                    frame.impedance != null && prior.impedance == null && prior.deletedAt == null -> {
                        val updated = requireNotNull(prior.withLateImpedance(prior, frame, profileFor(prior.memberId)))
                        updateImpedance(prior, updated)
                        Triple(profile, updated, prior.id)
                    }
                    else -> Triple(profile, entity, -1L)
                }
            }
        } catch (error: ArchiveFull) {
            if (!hold) throw error // History must count this as a failure and not acknowledge it.
            watchdog?.cancel()
            _session.value = WeighSession(
                WeighPhase.Done, frame.weightKg, true, false, frame.impedance, null, null,
                duplicate = false, token = _session.value?.token ?: nextSessionToken(), saveError = error.message,
            )
            _status.update { it.copy(message = error.message.orEmpty()) }
            return Outcome.Failed
        }
        val saved = id > 0
        if (saved && entity.id != 0L) {
            appendLog("已补全原记录的阻抗")
        } else if (saved) {
            appendLog(if (frame.impedance == null) "已保存体重（$source）" else "已保存体重和阻抗（$source）")
            _saved.tryEmit(SavedMeasurement(id, entity.weightKg))
        }
        val outcome = when {
            !saved -> Outcome.Duplicate
            entity.id != 0L -> Outcome.Updated
            else -> Outcome.Inserted
        }
        if (!hold) return outcome
        completedWeighing = CompletedWeighing(
            device.address, frame.weightKg, SystemClock.elapsedRealtime(), frame.measuredAtMillis,
            weightOnly = if (saved && frame.impedance == null) entity.copy(id = id) else null,
            rawWeight = frame.weightRaw,
            unit = frame.unit.name,
        )
        if (ignoreUntilOff) return outcome

        val metrics = metricsFor(profile, entity.measuredAt, frame.weightKg, frame.impedance)
        _live.value = liveFrom(frame, device, source, saved, duplicate = !saved, metrics = metrics)
        watchdog?.cancel()
        val token = _session.value?.takeIf { it.phase == WeighPhase.Live }?.token ?: nextSessionToken()
        _session.value = WeighSession(
            phase = WeighPhase.Done,
            weightKg = frame.weightKg,
            stable = true,
            waitingForImpedance = false,
            impedance = frame.impedance,
            metrics = metrics,
            savedId = id.takeIf { it > 0 && entity.memberId == selected.value.id },
            pendingAssignment = saved && entity.memberId == null,
            invalidImpedance = frame.invalidImpedance,
            duplicate = !saved,
            token = token,
        )
        return outcome
    }

    private fun publishSession(frame: ScaleFrame, waitingForImpedance: Boolean) {
        val token = _session.value?.takeIf { it.phase == WeighPhase.Live }?.token ?: nextSessionToken()
        _session.value = WeighSession(
            phase = WeighPhase.Live,
            weightKg = frame.weightKg,
            stable = frame.stabilized,
            waitingForImpedance = waitingForImpedance,
            impedance = frame.impedance,
            metrics = null,
            savedId = null,
            duplicate = false,
            token = token,
        )
        armWatchdog(token, waitingForImpedance)
    }

    private fun nextSessionToken(): Int {
        sessionToken += 1
        return sessionToken
    }

    private fun armIgnore() {
        ignoreJob?.cancel()
        ignoreJob = scope.launch {
            delay(2_500)
            ignoreUntilOff = false
        }
    }

    private fun armWatchdog(token: Int, waitingForImpedance: Boolean) {
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(if (waitingForImpedance) IMPEDANCE_WAIT_MS + 8_000 else 8_000)
            val current = _session.value
            if (current != null && current.token == token && current.phase != WeighPhase.Done) {
                _session.value = null
            }
        }
    }

    private fun metricsFor(
        profile: UserProfile,
        measuredAt: Long,
        weightKg: Double,
        impedance: Int?,
    ): BodyComposition? {
        val sex = profile.sex ?: return null
        val height = profile.heightCm ?: return null
        val age = profile.ageOn(Instant.ofEpochMilli(measuredAt).atZone(ZoneId.systemDefault()).toLocalDate()) ?: return null
        return BodyMetrics.compute(sex, age, height, weightKg, impedance)
    }

    private fun onSyncEnded(event: Event.SyncEnded) {
        connection.end()
        session = null
        val wait = reconnectDelay(reconnects)
        val device = target.value
        if (event.retryable && ledger.canReconnect && !cancelled && inForeground && wait != null && device != null) {
            reconnects++
            ledger = SyncLedger()
            currentResult.value = SyncSummary(SyncPhase.Connecting, ledger.progress)
            _sync.value = SyncStatus(true, "连接中断，准备重连（$reconnects/2）")
            reconnectJob = scope.launch {
                delay(wait)
                connect(device)
            }
        } else {
            finishSync(event.success, event.message)
        }
    }

    private fun finishSync(success: Boolean, message: String) {
        val result = ledger.finish(success, cancelled, message) ?: return
        connection.end()
        syncing = false
        session = null
        currentResult.value = result
        _sync.value = SyncStatus(false, result.phase.label)
        appendLog(result.phase.label)
        if (listenRequested) ensureScan()
    }

    private fun liveFrom(
        frame: ScaleFrame,
        device: ScaleDevice,
        source: String,
        saved: Boolean,
        duplicate: Boolean,
        metrics: BodyComposition?,
        waitingForImpedance: Boolean = false,
    ): LiveReading {
        return LiveReading(
            weightKg = frame.weightKg,
            weightNative = frame.weightNative,
            unitLabel = frame.unit.label,
            stable = frame.stabilized,
            steppedOff = false,
            impedance = frame.impedance,
            waitingForImpedance = waitingForImpedance,
            saved = saved,
            duplicate = duplicate,
            timeValid = frame.timeValid,
            deviceName = device.name,
            source = source,
            measuredAt = frame.measuredAtMillis,
            metrics = metrics,
        )
    }

    private fun prepareRadio(): Boolean {
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            _status.value = ListenStatus(false, false, "这台手机没有蓝牙")
            return false
        }
        if (!hasConnectPermission() || !hasScanPermission()) {
            _status.value = ListenStatus(false, false, "请先允许蓝牙访问")
            return false
        }
        if (!radioEnabled()) {
            _status.value = ListenStatus(false, false, "请先打开蓝牙")
            return false
        }
        return true
    }

    private fun ensureScan() {
        main.post { startScanInternal() }
    }

    @SuppressLint("MissingPermission")
    private fun startScanInternal() {
        if (!listenRequested || !inForeground || syncing || scanCallback != null) return
        val adapter = bluetoothAdapter()
        if (adapter == null || !radioEnabled()) {
            _status.value = ListenStatus(false, false, "请先打开蓝牙")
            return
        }
        if (!hasScanPermission()) {
            _status.value = ListenStatus(false, true, "没有蓝牙扫描权限")
            return
        }
        val scanner = try {
            adapter.bluetoothLeScanner ?: return retryScan("蓝牙扫描暂不可用")
        } catch (_: SecurityException) {
            _status.value = ListenStatus(false, true, "没有蓝牙扫描权限")
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (scanCallback === this && listenRequested && !syncing) onResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                if (scanCallback === this && listenRequested && !syncing) results.forEach(::onResult)
            }

            override fun onScanFailed(errorCode: Int) {
                if (scanCallback !== this) return
                scanCallback = null
                retryScan("扫描失败（$errorCode）")
            }
        }
        try {
            try {
                scanner.startScan(emptyList(), scanSettings(legacyOnly = false), callback)
            } catch (_: IllegalArgumentException) {
                scanner.startScan(emptyList(), scanSettings(legacyOnly = true), callback)
            }
        } catch (_: IllegalArgumentException) {
            retryScan("扫描参数不受支持")
            return
        } catch (_: IllegalStateException) {
            retryScan("扫描启动失败")
            return
        } catch (_: SecurityException) {
            _status.value = ListenStatus(false, true, "没有蓝牙扫描权限")
            return
        }
        broadcastEpoch++
        scanCallback = callback
        _status.value = ListenStatus(true, true, "正在监听。赤脚站稳，直到体重数字稳定")
        appendLog("开始扫描")
        restartJob?.cancel()
        restartJob = scope.launch {
            delay(20 * 60 * 1000)
            if (listenRequested && !syncing) {
                main.post {
                    if (scanCallback !== callback) return@post
                    stopScanInternal()
                    startScanInternal()
                }
            }
        }
    }

    private fun retryScan(reason: String) {
        restartJob?.cancel()
        if (!listenRequested || !inForeground || syncing) return
        val wait = scanRetryDelay(++scanFailures)
        val message = if (wait == null) "$reason，请点重新扫描" else "$reason，${wait / 1000} 秒后重试"
        _status.value = ListenStatus(false, radioEnabled(), message)
        appendLog(message)
        if (wait != null) restartJob = scope.launch {
            delay(wait)
            startScanInternal()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal() {
        broadcastEpoch++
        val callback = scanCallback ?: return
        scanCallback = null
        try {
            bluetoothAdapter()?.bluetoothLeScanner?.stopScan(callback)
        } catch (_: IllegalStateException) {
            // Bluetooth was disabled while stopping the scan.
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun onResult(result: ScanResult) {
        val record = result.scanRecord
        val name = record?.deviceName ?: try {
            result.device.name
        } catch (_: SecurityException) {
            null
        }
        val payload = payloadOf(record)
        if (!isCandidate(name, record?.serviceUuids, payload)) return
        val address = try {
            normalAddress(result.device.address) ?: return
        } catch (_: SecurityException) {
            return
        }
        val seen = result.timestampNanos / 1_000_000L
        if (!freshAdvertisement(seen, devices[address]?.lastSeenElapsedMs, SystemClock.elapsedRealtime())) return
        val device = ScaleDevice(
            address = address,
            name = if (name.isNullOrBlank()) "小米体脂秤" else name,
            rssi = result.rssi,
            lastSeenElapsedMs = seen,
        )
        remember(device)
        val frame = payload?.let(ScaleParser::parseV2) ?: return
        val state = choice.value
        if (state.busy || !state.loaded) return
        val epoch = broadcastEpoch
        val ticket = metricsLock.generation
        if (!acceptsScale(device.address)) return
        // Allow concurrent advertisements to arrive before treating an unpaired scale as unique.
        scope.launch {
            if (state.preferred == null) delay(600)
            if (epoch == broadcastEpoch) enqueue(Event.Seen(device, frame, epoch), ticket)
        }
    }

    private fun payloadOf(record: android.bluetooth.le.ScanRecord?): ByteArray? {
        if (record == null) return null
        val direct = record.getServiceData(ParcelUuid(ScaleIds.BODY_COMPOSITION))
        if (direct != null && direct.size >= 13) return direct.copyOf(13)
        val bytes = record.bytes ?: return null
        return ScaleParser.extractServiceData(bytes, 0x181B)
    }

    private fun remember(device: ScaleDevice) {
        if (!_status.value.bluetoothOn) return
        scanFailures = 0
        devices[device.address] = device
        publishNearbyDevices()
    }

    private fun publishNearbyDevices() {
        val now = SystemClock.elapsedRealtime()
        devices.values.removeAll { now - it.lastSeenElapsedMs > DEVICE_EXPIRY_MS }
        _deviceList.value = nearbyDevices(choice.value.preferred, devices.values, now)

        val oldest = devices.values.minOfOrNull { it.lastSeenElapsedMs }
        if (oldest == null) {
            deviceExpiryJob?.cancel()
            deviceExpiryJob = null
        } else if (deviceExpiryJob == null) {
            deviceExpiryJob = scope.launch {
                delay(oldest + DEVICE_EXPIRY_MS + 1 - now)
                deviceExpiryJob = null
                publishNearbyDevices()
            }
        }
    }

    private fun appendLog(message: String) {
        val line = LocalTime.now().format(logClock) + "  " + message
        synchronized(logLines) {
            logLines.addLast(line)
            while (logLines.size > 80) logLines.removeFirst()
            _logs.value = logLines.toList()
        }
    }

    private fun radioEnabled(): Boolean = try {
        hasConnectPermission() && bluetoothAdapter()?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    private fun bluetoothAdapter(): BluetoothAdapter? {
        return app.getSystemService(BluetoothManager::class.java)?.adapter
    }

    private fun hasScanPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 31) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    private sealed interface Event {
        data class Seen(val device: ScaleDevice, val frame: ScaleFrame, val epoch: Long) : Event
        data class Count(val count: Int) : Event
        data class Frame(val frame: ScaleFrame, val source: String, val device: ScaleDevice, val counted: Boolean) : Event
        data class WeightTimeout(val pending: PendingFrame) : Event
        data class Info(val info: DeviceInfo) : Event
        data class Progress(val message: String) : Event
        data class Log(val message: String) : Event
        data class HistoryReady(val onStored: (Boolean) -> Unit) : Event
        data class SyncEnded(val success: Boolean, val message: String, val retryable: Boolean = false) : Event
    }

    private companion object {
        fun scanSettings(legacyOnly: Boolean): ScanSettings {
            return ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setLegacy(legacyOnly)
                .build()
        }

        fun isScaleName(name: String?): Boolean {
            if (name.isNullOrBlank()) return false
            val normalized = name.uppercase(Locale.US)
            return normalized.contains("MIBFS") ||
                normalized.contains("MIBCS") ||
                normalized.contains("MI SCALE") ||
                normalized.contains("MI_SCALE") ||
                normalized.contains("XMTZC")
        }

        fun isCandidate(name: String?, services: List<ParcelUuid>?, payload: ByteArray?): Boolean {
            if (payload != null) return true
            val ids = services.orEmpty().map { it.uuid }
            if (ScaleIds.BODY_COMPOSITION in ids) return true
            return isScaleName(name)
        }
    }
}
