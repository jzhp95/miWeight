package com.miweight.data

import com.miweight.protocol.ScaleUnit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

fun MeasurementEntity.csvRow(): String {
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
    ).joinToString(",") { csv(it) }
}

fun csvHeader(): String {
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
    ).joinToString(",")
}

fun MeasurementEntity.unitLabel(): String {
    return runCatching { ScaleUnit.valueOf(unit).label }.getOrDefault(unit)
}

private fun num(value: Double?): String {
    if (value == null) return ""
    return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
}

private fun csv(value: String): String {
    if (value.none { it == ',' || it == '"' || it == '\n' }) return value
    return "\"" + value.replace("\"", "\"\"") + "\""
}
