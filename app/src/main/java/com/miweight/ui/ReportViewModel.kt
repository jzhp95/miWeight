package com.miweight.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.miweight.MiWeightApplication
import com.miweight.data.MeasurementEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val REPORT_ARG_PERIOD = "period"
internal const val REPORT_ARG_START = "startEpochDay"
private const val REPORT_PERIOD_KEY = "reportPeriod"
private const val REPORT_START_KEY = "reportStart"
private const val REPORT_SELECTED_KEY = "reportSelectedDay"
private const val REPORT_BROWSING_KEY = "reportBrowsing"

internal const val REPORT_LOADING = "正在读取记录"
internal const val REPORT_READ_FAILED = "记录读取失败，请重试"

internal data class ReportRequest(val window: ReportWindow?, val zone: ZoneId)

// Keep the computation a child of the subscription. A read error cancels
// outstanding work before the caller displays the retry action.
internal suspend fun collectReports(
    history: Flow<List<MeasurementEntity>>,
    requests: Flow<ReportRequest>,
    build: suspend (List<MeasurementEntity>, ReportWindow, ZoneId) -> ReportBundle,
    publish: (ReportBundle) -> Unit,
) {
    combine(history, requests) { rows, request -> rows to request }
        .collectLatest { (rows, request) ->
            val window = request.window ?: return@collectLatest
            val result = withContext(Dispatchers.Default) { build(rows, window, request.zone) }
            publish(result)
        }
}

class ReportViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private var historyJob: Job? = null
    private val requests = MutableStateFlow(ReportRequest(null, ZoneId.systemDefault()))
    internal var window by mutableStateOf<ReportWindow?>(null)
        private set
    internal var bundle by mutableStateOf<ReportBundle?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var selectedDate by mutableStateOf(saved.get<Long>(REPORT_SELECTED_KEY)?.let { epoch ->
        runCatching { LocalDate.ofEpochDay(epoch) }.getOrNull()
    })
        private set
    var browsing by mutableStateOf(saved.get<Boolean>(REPORT_BROWSING_KEY) == true)
        private set

    init {
        reload()
        viewModelScope.launch {
            var zone = ZoneId.systemDefault()
            var day = LocalDate.now(zone)
            while (isActive) {
                delay(minOf(60_000L, millisUntilNextLocalDay(Instant.now(), zone)))
                val currentZone = ZoneId.systemDefault()
                val today = LocalDate.now(currentZone)
                if (zone != currentZone || day != today) {
                    zone = currentZone
                    day = today
                    refreshWindow()
                }
            }
        }
    }

    fun retry() = reload()

    fun page(delta: Int) {
        val today = LocalDate.now(ZoneId.systemDefault())
        val current = window ?: return
        val next = pageWindow(current, delta, today) ?: return
        saved[REPORT_PERIOD_KEY] = next.period.name
        saved[REPORT_START_KEY] = next.start.toEpochDay()
        refreshWindow()
    }

    fun select(date: LocalDate?) {
        selectedDate = date
        if (date == null) saved.remove<Long>(REPORT_SELECTED_KEY)
        else saved[REPORT_SELECTED_KEY] = date.toEpochDay()
    }

    fun openDetails() {
        browsing = true
        saved[REPORT_BROWSING_KEY] = true
        select(null)
    }

    fun openDay(date: LocalDate) {
        browsing = true
        saved[REPORT_BROWSING_KEY] = true
        select(date)
    }

    fun closeDetails() {
        browsing = false
        saved[REPORT_BROWSING_KEY] = false
        select(null)
    }

    private fun reload() {
        historyJob?.cancel()
        failed = false
        bundle = null
        refreshWindow()
        historyJob = viewModelScope.launch {
            try {
                collectReports(repository.history, requests, { rows, range, zone ->
                    aggregateReports(rows, range, null, Instant.now(), zone)
                }) { result ->
                    bundle = result
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                bundle = null
                failed = true
                error = REPORT_READ_FAILED
            }
        }
    }

    private fun refreshWindow() {
        val zone = ZoneId.systemDefault()
        val resolved = resolveReportWindow(
            savedPeriod = saved[REPORT_PERIOD_KEY],
            savedStart = saved[REPORT_START_KEY],
            argPeriod = saved[REPORT_ARG_PERIOD],
            argStart = saved[REPORT_ARG_START],
            today = LocalDate.now(zone),
        )
        val request = ReportRequest(resolved, zone)
        if (requests.value != request) bundle = null
        window = resolved
        error = when {
            resolved == null -> REPORT_DATE_INVALID
            failed -> REPORT_READ_FAILED
            else -> null
        }
        requests.value = request
    }
}

internal fun resolveReportWindow(
    savedPeriod: String?,
    savedStart: Long?,
    argPeriod: String?,
    argStart: Long?,
    today: LocalDate,
): ReportWindow? {
    val periodName = savedPeriod ?: argPeriod
    val start = savedStart ?: argStart
    val period = periodName?.let { name -> ReportPeriod.entries.firstOrNull { it.name == name } } ?: return null
    val day = start?.let { runCatching { LocalDate.ofEpochDay(it) }.getOrNull() } ?: return null
    if (day.isAfter(today)) return null
    val (boundStart, end) = runCatching { periodBounds(period, day) }.getOrNull() ?: return null
    if (boundStart != day) return null
    val window = ReportWindow(period, day, end, minOf(end, today))
    if (!canCompare(window)) return null
    return window
}
