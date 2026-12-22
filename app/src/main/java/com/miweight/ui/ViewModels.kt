package com.miweight.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.miweight.MiWeightApplication
import android.content.ClipData
import android.content.pm.PackageManager
import com.miweight.data.CsvScope
import com.miweight.data.MeasurementEntity
import com.miweight.data.ManualMeasurement
import com.miweight.data.RecordOrigin
import com.miweight.data.RecordTag
import com.miweight.data.RecordTags
import com.miweight.data.UserProfile
import com.miweight.data.normalizeNote
import com.miweight.data.describeExport
import com.miweight.data.shareBlock
import com.miweight.protocol.Sex
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MeasureViewModel(app: Application) : AndroidViewModel(app) {
    private val weightApp = app as MiWeightApplication
    private val repository = weightApp.repository
    private val opened = repository.selection.value
    val members = repository.members
    val currentMemberId = repository.selection.value.id
    val pendingCount = repository.pendingCount

    val status = repository.status
    val sync = repository.sync
    internal val choice = repository.deviceChoice
    internal val syncResult = repository.syncResult
    internal val syncTarget = repository.syncTarget
    fun prefer(address: String?) = repository.prefer(address)
    fun loadChoice() = repository.loadChoice()
    val live = repository.live
    val weighSession = repository.weighSession
    val devices = repository.deviceList
    val info = repository.deviceInfo
    val logs = repository.logs
    val recent = repository.recent.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())
    val goal = repository.goals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)
    val profile = repository.profile.filterNotNull().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), UserProfile())
    private val loaded = MutableStateFlow(false)
    val profileLoaded = loaded.asStateFlow()

    init {
        viewModelScope.launch {
            repository.profile.filterNotNull().first()
            loaded.value = true
        }
    }

    fun start() = repository.startListening()
    fun rescan() = repository.rescan()
    fun stop() = repository.stopListening()
    fun sync(address: String) = repository.syncHistory(address)
    fun cancelSync() = repository.cancelSync()
    fun dismissWeigh() = repository.dismissWeigh()
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val opened = repository.selection.value
    private val gate = HistoryResults()
    private var zone = ZoneId.systemDefault()
    private val requests = MutableStateFlow(gate.begin(HistoryQuery())!!)
    var failed by mutableStateOf(false)
        private set
    fun isReady(rows: List<MeasurementEntity>) = gate.ready && !failed && gate.rows == rows
    val history = requests.flatMapLatest { token ->
        val next = gate.query
        val requestZone = zone
        if (next.keyword.isNotEmpty()) delay(HISTORY_QUERY_DEBOUNCE_MS)
        repository.history.mapLatest { rows ->
            val filtered = withContext(Dispatchers.Default) { rows.filterHistory(next, requestZone) { ensureActive() } }
            if (gate.publish(token, filtered)) filtered else gate.rows
        }.catch { error ->
            if (error is CancellationException) throw error
            if (requests.value == token) failed = true
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    fun retry() = updateQuery(query)

    fun refreshZone() {
        if (zone != ZoneId.systemDefault()) retry()
    }

    internal val query: HistoryQuery get() = gate.query
    var keyword: String
        get() = gate.query.keyword
        set(value) { updateQuery(gate.query.copy(keyword = value)) }
    var rangeError by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var selecting by mutableStateOf(false)
        private set
    var compareIds by mutableStateOf<List<Long>>(emptyList())
        private set
    var compareMessage by mutableStateOf<String?>(null)
        private set

    fun beginCompare() {
        selecting = true
        compareMessage = null
    }

    fun pressCompare(id: Long) {
        selecting = true
        val next = toggleCompare(compareIds, id)
        compareIds = next.ids
        compareMessage = next.message
    }

    fun exitCompare() {
        selecting = false
        compareIds = emptyList()
        compareMessage = null
    }

    fun retainVisible(present: Set<Long>) {
        val next = retainCompare(compareIds, present)
        if (next != compareIds) {
            compareIds = next
            compareMessage = null
        }
    }

    fun setPart(part: DayPart?) = updateQuery(gate.query.copy(part = part))

    internal fun setOrigin(origin: RecordOrigin?) = updateQuery(gate.query.copy(origin = origin))

    fun setHasFat(hasFat: Boolean?) = updateQuery(gate.query.copy(hasFat = hasFat))

    internal fun toggleRequiredTag(tag: RecordTag) =
        updateQuery(gate.query.copy(requiredMask = RecordTags.toggle(gate.query.requiredMask, tag)))

    fun setRange(from: LocalDate?, to: LocalDate?) = updateQuery(gate.query.copy(from = from, to = to))

    fun resetQuery() {
        rangeError = null
        updateQuery(HistoryQuery())
    }

    private fun updateQuery(next: HistoryQuery) {
        val token = gate.begin(next) ?: run {
            rangeError = "日期范围无效"
            return
        }
        rangeError = null
        selection = null
        failed = false
        zone = ZoneId.systemDefault()
        requests.value = token
    }
    private var selection by mutableStateOf<HistoryExport?>(null)
    val exportCount get() = selection?.rows?.size
    val filteredExport get() = selection?.query != HistoryQuery()
    var exportScope by mutableStateOf(CsvScope.Summary)
        private set
    private var exporting = false

    fun requestExport(rows: List<MeasurementEntity>) {
        if (exporting || failed) return
        if (zone != ZoneId.systemDefault()) {
            refreshZone()
            return
        }
        selection = gate.snapshot(rows, zone) ?: return
        exportScope = CsvScope.Summary
        message = null
    }

    fun requestAll(rows: List<MeasurementEntity>) {
        if (exporting) return
        selection = HistoryExport(rows.toList(), HistoryQuery(), ZoneId.systemDefault())
        exportScope = CsvScope.Summary
        message = null
    }

    fun chooseScope(scope: CsvScope) {
        exportScope = scope
    }

    fun cancelExport() {
        selection = null
    }

    fun confirmExport(context: Context) {
        val confirmed = selection ?: return
        val count = confirmed.rows.size
        if (exporting) return
        val scope = exportScope
        selection = null
        exporting = true
        viewModelScope.launch {
            try {
                val described = describeExport(scope)
                val file = repository.exportCsv(opened, scope, confirmed.rows, confirmed::currentRows)
                opened.checkCurrent(repository.selection.value)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, if (scope == CsvScope.Summary) "轻衡摘要 $count 条" else "轻衡完整记录 $count 条")
                    clipData = ClipData.newRawUri("导出记录", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val handlers = context.packageManager.queryIntentActivities(send, PackageManager.MATCH_DEFAULT_ONLY)
                val blocked = shareBlock(handlers.size)
                if (blocked != null) {
                    message = blocked
                    file.delete()
                    return@launch
                }
                // The chooser grants temporary URI access only to the selected receiver.
                context.startActivity(Intent.createChooser(send, described.fields.joinToString("、")))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message = error.message ?: "导出失败"
            } finally {
                exporting = false
            }
        }
    }
}

class ManualMeasurementViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val opened = repository.selection.value

    var saving by mutableStateOf(false)
        private set
    var savedId by mutableStateOf<Long?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun consumeSaved() { savedId = null }

    fun clearError() {
        error = null
    }

    fun save(weight: String, measuredAt: LocalDateTime, original: MeasurementEntity?, note: String, tagsMask: Int, unchanged: Boolean) {
        if (saving || savedId != null) return
        val entry = try {
            if (original != null && unchanged) null
            else ManualMeasurement.parse(weight, measuredAt, Instant.now(), ZoneId.systemDefault())
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message
            return
        }
        saving = true
        error = null
        viewModelScope.launch {
            try {
                val memo = normalizeNote(note)
                val mask = RecordTags.checked(tagsMask)
                savedId = if (original == null) repository.addManualMeasurement(opened, requireNotNull(entry), memo, mask)
                else {
                    repository.edit(opened, original, entry, memo, mask)
                    original.id
                }
            } catch (invalid: IllegalArgumentException) {
                error = invalid.message
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存失败，请重试"
            } finally {
                saving = false
            }
        }
    }
}

class DetailViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val opened = repository.selection.value
    private val id = checkNotNull(savedStateHandle.get<String>("id")).toLong()
    val entity = repository.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)

    var deleteError by mutableStateOf<String?>(null)
        private set

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                deleteError = null
                repository.delete(opened, id)
                onDone()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                deleteError = e.message ?: "移入回收站失败，请重试"
            }
        }
    }
}

class ProfileViewModel(app: Application) : AndroidViewModel(app) {
    private val weightApp = app as MiWeightApplication
    private val repository = weightApp.repository
    private val opened = repository.selection.value

    var sex by mutableStateOf<Sex?>(null)
    var heightText by mutableStateOf("")
    var birthday by mutableStateOf<LocalDate?>(null)
    var message by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            val saved = repository.profile.filterNotNull().first()
            sex = saved.sex
            heightText = saved.heightCm?.toHeightText().orEmpty()
            birthday = saved.birthday
        }
    }

    fun save(onDone: () -> Unit = {}) {
        val height = heightText.toDoubleOrNull()
        val chosenSex = sex
        val chosenBirthday = birthday
        when {
            chosenSex == null || chosenBirthday == null -> {
                message = "还差性别或生日"
                return
            }
            chosenBirthday.year < com.miweight.data.FIRST_YEAR || chosenBirthday.isAfter(LocalDate.now()) -> {
                message = "生日应在 1900 年至今天之间"
                return
            }
            height == null || height !in 100.0..220.0 -> {
                message = "身高需要在 100 到 220 厘米之间"
                return
            }
        }
        viewModelScope.launch {
            try {
                repository.saveProfile(opened, UserProfile(chosenSex, height, chosenBirthday))
                onDone()
            } catch (error: CancellationException) {
                throw error
            } catch (error: IllegalArgumentException) {
                message = error.message
            } catch (_: Exception) {
                message = "资料或历史指标更新失败，请重试"
            }
        }
    }
}

private fun Double.toHeightText(): String {
    return if (this % 1.0 == 0.0) toInt().toString() else toString()
}
