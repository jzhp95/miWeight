package com.miweight.data

import com.miweight.protocol.ScaleUnit
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

enum class CsvScope { Summary, Full }

internal data class ExportDescription(val fields: List<String>, val privacy: String?)

internal fun describeExport(scope: CsvScope): ExportDescription = when (scope) {
    CsvScope.Summary -> ExportDescription(
        listOf("测量时间", "体重kg", "体脂率", "肌肉量kg", "水分率"),
        null,
    )
    CsvScope.Full -> ExportDescription(
        csvHeader(CsvScope.Full).split(","),
        "完整导出包含设备地址、原始数据、个人资料、备注和标签。请确认接收方。",
    )
}

internal fun shareBlock(handlerCount: Int): String? =
    if (handlerCount <= 0) "没有可分享的应用" else null

internal const val EXPORT_MAX_AGE_MS = 24L * 60 * 60 * 1000

internal fun exportExpired(modifiedAt: Long, nowMillis: Long, maxAge: Long = EXPORT_MAX_AGE_MS): Boolean =
    nowMillis - modifiedAt > maxAge

internal fun verifiedExport(confirmed: List<MeasurementEntity>, current: List<MeasurementEntity>, scope: CsvScope): String {
    require(confirmed == current) { "记录已变化，请重新确认导出" }
    return renderCsv(confirmed.asReversed(), scope)
}

private val exportFile = Regex("miweight-[0-9]+[.]csv")

internal fun purgeExpiredExports(dir: File, nowMillis: Long) {
    if (!dir.isDirectory) return
    dir.listFiles()?.forEach { file ->
        if (exportFile.matches(file.name) && file.isFile && exportExpired(file.lastModified(), nowMillis)) file.delete()
    }
}

fun renderCsv(rows: List<MeasurementEntity>, scope: CsvScope): String = buildString {
    append('\uFEFF')
    append(csvHeader(scope))
    append("\r\n")
    rows.forEach { row ->
        append(row.csvRow(scope))
        append("\r\n")
    }
}

internal fun csvNumber(value: Double?): String = num(value)

fun MeasurementEntity.csvRow(scope: CsvScope = CsvScope.Full): String {
    if (scope == CsvScope.Summary) {
        val measured = Instant.ofEpochMilli(measuredAt).atZone(ZoneId.systemDefault()).format(fullTime)
        return listOf(measured, num(weightKg), num(bodyFat), num(muscleKg), num(water)).joinToString(",") { csv(it) }
    }
    return fullCsvRow()
}

private fun MeasurementEntity.fullCsvRow(): String {
    val manual = source == ManualMeasurement.SOURCE
    val measured = Instant.ofEpochMilli(measuredAt).atZone(ZoneId.systemDefault()).format(fullTime)
    val recorded = Instant.ofEpochMilli(recordedAt).atZone(ZoneId.systemDefault()).format(fullTime)
    return listOf(
        recorded,
        measured,
        when {
            manual -> "手动"
            scaleTimeValid -> "秤"
            else -> "手机"
        },
        source,
        deviceName,
        deviceAddress,
        num(weightKg),
        num(weightNative),
        unitLabel(),
        if (manual) "" else weightRaw.toString(),
        impedance?.toString() ?: "",
        num(bmi),
        bmiLabel.orEmpty(),
        num(bodyFat),
        bodyFatLabel.orEmpty(),
        num(fatMassKg),
        num(fatVsIdealKg),
        num(water),
        waterLabel.orEmpty(),
        num(muscleKg),
        num(musclePercent),
        num(boneKg),
        boneLabel.orEmpty(),
        num(lbmKg),
        num(visceralFat),
        visceralLabel.orEmpty(),
        num(bmr),
        num(protein),
        proteinLabel.orEmpty(),
        num(idealWeightKg),
        metabolicAge?.toString() ?: "",
        bodyType.orEmpty(),
        sex.orEmpty(),
        ageYears?.toString() ?: "",
        num(heightCm),
        rssi?.toString() ?: "",
        rawHex,
        if (manual) "" else "%02X %02X".format(control0, control1),
        note.orEmpty(),
        RecordTags.formatCell(tagsMask),
    ).joinToString(",") { csv(it) }
}

fun csvHeader(scope: CsvScope = CsvScope.Full): String {
    if (scope == CsvScope.Summary) {
        return listOf("测量时间", "体重kg", "体脂率", "肌肉量kg", "水分率").joinToString(",")
    }
    return fullCsvHeader()
}

private fun fullCsvHeader(): String {
    return listOf(
        "记录时间",
        "测量时间",
        "时间来源",
        "数据来源",
        "设备名",
        "设备地址",
        "体重kg",
        "原始读数",
        "单位",
        "体重原始值",
        "阻抗欧姆",
        "BMI",
        "BMI评价",
        "体脂率",
        "体脂评价",
        "脂肪量kg",
        "相对标准脂肪量kg",
        "水分率",
        "水分评价",
        "肌肉量kg",
        "肌肉率",
        "骨量kg",
        "骨量评价",
        "去脂体重kg",
        "内脏脂肪",
        "内脏脂肪评价",
        "基础代谢kcal",
        "蛋白质",
        "蛋白质评价",
        "理想体重kg",
        "体年龄",
        "体型",
        "性别",
        "年龄",
        "身高cm",
        "信号",
        "原始数据",
        "控制字",
        "备注",
        "标签",
    ).joinToString(",")
}

fun MeasurementEntity.unitLabel(): String {
    return runCatching { ScaleUnit.valueOf(unit).label }.getOrDefault(unit)
}

private fun num(value: Double?): String {
    if (value == null) return ""
    return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
}

private fun csv(raw: String): String {
    val value = if (raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@') && raw.toDoubleOrNull() == null) "'$raw" else raw
    if (value.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return value
    return "\"" + value.replace("\"", "\"\"") + "\""
}
