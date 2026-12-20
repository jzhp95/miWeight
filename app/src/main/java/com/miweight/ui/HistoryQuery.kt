package com.miweight.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.miweight.data.MeasurementEntity
import com.miweight.data.RecordOrigin
import com.miweight.data.recordOrigin
import java.time.LocalDate
import java.time.ZoneId

internal const val HISTORY_QUERY_DEBOUNCE_MS = 250L

internal data class HistoryQuery(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val part: DayPart? = null,
    val origin: RecordOrigin? = null,
    val requiredMask: Int = 0,
    val keyword: String = "",
    val hasFat: Boolean? = null,
) {
    fun reversed(): Boolean = from != null && to != null && from.isAfter(to)
}

internal fun List<MeasurementEntity>.filterHistory(query: HistoryQuery, zone: ZoneId): List<MeasurementEntity> {
    require(!query.reversed()) { "日期范围无效" }
    val needle = query.keyword.trim()
    return asSequence()
        .filter { it.deletedAt == null }
        .filter { row ->
            val day = row.measuredAt.localDay(zone)
            (query.from == null || !day.isBefore(query.from)) &&
                (query.to == null || !day.isAfter(query.to)) &&
                (query.part == null || row.measuredAt.dayPart(zone) == query.part) &&
                (query.origin == null || row.recordOrigin() == query.origin) &&
                (query.requiredMask == 0 || row.tagsMask and query.requiredMask == query.requiredMask) &&
                (needle.isEmpty() || row.note.orEmpty().contains(needle, ignoreCase = true)) &&
                (query.hasFat == null || (row.bodyFat != null) == query.hasFat)
        }
        .sortedWith(compareByDescending<MeasurementEntity> { it.measuredAt }.thenByDescending { it.id })
        .toList()
}

internal data class HistoryExport(
    val rows: List<MeasurementEntity>,
    val query: HistoryQuery,
    val zone: ZoneId,
) {
    fun currentRows(active: List<MeasurementEntity>): List<MeasurementEntity> {
        require(zone == ZoneId.systemDefault()) { "时区已变化，请重新确认导出" }
        return if (query == HistoryQuery()) active else active.filterHistory(query, zone)
    }
}

internal class HistoryResults {
    private var generation = 0L
    var rows: List<MeasurementEntity> = emptyList()
        private set
    var ready by mutableStateOf(false)
        private set
    var query by mutableStateOf(HistoryQuery())
        private set

    fun begin(next: HistoryQuery): Long? {
        if (next.reversed()) return null
        ready = false
        generation += 1
        query = next
        return generation
    }

    fun snapshot(visible: List<MeasurementEntity>, zone: ZoneId): HistoryExport? {
        if (!ready || visible.isEmpty() || visible != rows) return null
        return HistoryExport(visible.toList(), query, zone)
    }

    fun publish(token: Long, filtered: List<MeasurementEntity>): Boolean {
        if (token != generation) return false
        rows = filtered
        ready = true
        return true
    }
}

internal fun exportCountLine(count: Int) = "$count 条"
