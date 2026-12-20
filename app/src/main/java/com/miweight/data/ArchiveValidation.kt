package com.miweight.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal const val FIRST_YEAR = 1900
private val earliest = LocalDate.of(FIRST_YEAR, 1, 1).atStartOfDay().toInstant(ZoneOffset.MAX).toEpochMilli()

internal fun UserProfile.validateForSave(today: LocalDate = LocalDate.now()) {
    require(heightCm == null || heightCm in 100.0..220.0) { "身高需要在 100 到 220 厘米之间" }
    require(birthday == null || birthday.year >= FIRST_YEAR && !birthday.isAfter(today)) {
        "生日应在 1900 年至今天之间"
    }
}

private fun Double?.within(max: Double, min: Double = 0.0) = this == null || this in min..max

internal fun MeasurementEntity.validateImported(now: Instant) {
    require((note?.length ?: 0) <= 500) { "备份中的备注超过 500 字" }
    val latest = now.toEpochMilli()
    require(measuredAt in earliest..latest && recordedAt in earliest..latest &&
        (deletedAt == null || deletedAt in earliest..latest)) { "备份中有超出范围或未来的记录时间" }
    require(weightKg in 1.0..250.0 && weightNative.isFinite() && weightNative > 0 &&
        weightRaw in 0..65535 && control0 in 0..255 && control1 in 0..255 &&
        (impedance == null || impedance in 1..3000) && (rssi == null || rssi in -127..127)
    ) { "备份中的称重数据无效" }
    require(heightCm.within(220.0, 100.0) && (ageYears == null || ageYears in 0..200) &&
        (metabolicAge == null || metabolicAge in 0..200) && bmi.within(250.0) &&
        bodyFat.within(100.0) && water.within(100.0) && musclePercent.within(100.0) &&
        protein.within(100.0) && visceralFat.within(100.0) && bmr.within(20000.0) &&
        fatMassKg.within(weightKg) && fatVsIdealKg.within(250.0, -250.0) &&
        muscleKg.within(weightKg) && boneKg.within(weightKg) && lbmKg.within(weightKg) &&
        idealWeightKg.within(250.0)) { "备份中的身体指标无效或超出范围" }
}
