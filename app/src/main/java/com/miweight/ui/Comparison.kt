package com.miweight.ui

import java.math.BigDecimal
import java.time.ZoneId

internal data class ComparisonLine(
    val label: String,
    val earlier: String,
    val later: String,
    val delta: String,
    val valueUnit: String,
)

internal data class Comparison(
    val earlier: com.miweight.data.MeasurementEntity,
    val later: com.miweight.data.MeasurementEntity,
    val lines: List<ComparisonLine>,
)

internal data class ComparePick(val ids: List<Long>, val message: String?)

internal data class PlainShare(val text: String)

private data class CompareField(
    val label: String,
    val read: (com.miweight.data.MeasurementEntity) -> Double?,
    val decimals: Int,
    val unit: String,
)

private val compareFields = listOf(
    CompareField("体重", { it.weightKg }, 2, "kg"),
    CompareField("BMI", { it.bmi }, 1, ""),
    CompareField("体脂", { it.bodyFat }, 1, "个百分点"),
    CompareField("水分", { it.water }, 1, "个百分点"),
    CompareField("肌肉", { it.muscleKg }, 2, "kg"),
    CompareField("脂肪量", { it.fatMassKg }, 2, "kg"),
    CompareField("去脂体重", { it.lbmKg }, 2, "kg"),
    CompareField("基础代谢", { it.bmr }, 0, "kcal"),
)

internal fun compareRecords(
    first: com.miweight.data.MeasurementEntity,
    second: com.miweight.data.MeasurementEntity,
): Comparison {
    val ordered = listOf(first, second).sortedWith(compareBy({ it.measuredAt }, { it.id }))
    val earlier = ordered[0]
    val later = ordered[1]
    val lines = compareFields.map { field ->
        val left = field.read(earlier)
        val right = field.read(later)
        ComparisonLine(
            label = field.label,
            valueUnit = if (field.unit == "个百分点") "%" else field.unit,
            earlier = left.shown(field.decimals),
            later = right.shown(field.decimals),
            delta = if (left == null || right == null) "—" else signedDifference(right, left, field.decimals, field.unit),
        )
    }
    return Comparison(earlier, later, lines)
}

internal fun ComparisonLine.caption(): String =
    if (valueUnit.isEmpty()) label else "$label（$valueUnit）"

internal fun comparisonText(comparison: Comparison, zone: ZoneId): String {
    val start = comparison.earlier.measuredAt.localDay(zone)
    val end = comparison.later.measuredAt.localDay(zone)
    return buildString {
        appendLine("轻衡对比")
        appendLine("$start 至 $end")
        appendLine("各 1 条")
        comparison.lines.forEach { line ->
            appendLine("${line.caption()} ${line.earlier} → ${line.later} ${line.delta}")
        }
    }.trimEnd()
}

internal fun comparisonShare(comparison: Comparison, zone: ZoneId) = PlainShare(comparisonText(comparison, zone))

internal fun ReportBundle.shareText(metric: Metric): String = reportShareText(window, reports.getValue(metric))

internal fun reportShareText(window: ReportWindow, report: PeriodReport): String = buildString {
    appendLine("轻衡报告")
    appendLine("${window.start} 至 ${window.through}")
    appendLine(periodSampleLine(report))
    val mean = report.dayAverage?.roundedPlain(report.metric.decimals) ?: "—"
    appendLine("${report.metric.title} $mean ${report.metric.unit}")
    append(comparisonLine(report))
}.trimEnd()

internal fun toggleCompare(selected: List<Long>, id: Long): ComparePick {
    if (id in selected) return ComparePick(selected.filterNot { it == id }, null)
    if (selected.size >= 2) return ComparePick(selected, "请先取消一条")
    return ComparePick(selected + id, null)
}

internal fun retainCompare(selected: List<Long>, present: Set<Long>): List<Long> =
    selected.filter { it in present }

private fun Double?.shown(decimals: Int): String = this?.roundedPlain(decimals) ?: "—"

private fun signedDifference(later: Double, earlier: Double, decimals: Int, unit: String): String {
    val delta = BigDecimal(later.toString()).subtract(BigDecimal(earlier.toString())).toDouble()
    val text = delta.roundedPlain(decimals)
    val signed = when {
        text.startsWith("-") -> "−${text.drop(1)}"
        text.toBigDecimal().signum() == 0 -> text
        else -> "+$text"
    }
    return if (unit.isEmpty()) signed else "$signed $unit"
}
