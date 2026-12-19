package com.miweight.ui

import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementEntity

internal fun MeasurementEntity.measurementStatus(): String {
    val manual = source == ManualMeasurement.SOURCE
    val origin = if (manual) deviceName.takeIf { it.isNotBlank() } ?: source else null
    val status = when {
        bodyFat != null -> "体脂 ${bodyFat.digits(1)}%"
        manual -> "仅体重"
        control1 and 0x02 != 0 && impedance !in 1..3000 -> "仅体重 · 阻抗异常"
        impedance == null -> "仅体重 · 未测得阻抗"
        sex == null || ageYears == null || heightCm == null -> "已测阻抗 · 待完善资料"
        else -> "已测阻抗 · 未能计算体脂"
    }
    return listOfNotNull(origin, status).joinToString(" · ")
}
