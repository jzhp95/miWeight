package com.miweight.data

import com.miweight.protocol.BodyMetrics
import com.miweight.protocol.ScaleFrame
import java.time.Instant
import java.time.ZoneId

object MeasurementMapper {
    fun toEntity(
        frame: ScaleFrame,
        profile: UserProfile,
        source: String,
        deviceAddress: String,
        deviceName: String,
        rssi: Int?,
        receivedAt: Long,
    ): MeasurementEntity {
        val measuredAt = frame.measuredAtMillis ?: receivedAt
        return applyMetrics(
            MeasurementEntity(
                dedupKey = frame.dedupKey(deviceAddress, receivedAt),
                recordedAt = receivedAt,
                measuredAt = measuredAt,
                scaleTimeValid = frame.timeValid && frame.measuredAtMillis != null,
                deviceAddress = deviceAddress,
                deviceName = deviceName,
                source = source,
                rssi = rssi,
                weightKg = frame.weightKg,
                weightNative = frame.weightNative,
                weightRaw = frame.weightRaw,
                unit = frame.unit.name,
                impedance = frame.impedance,
                stabilized = frame.stabilized,
                control0 = frame.control0,
                control1 = frame.control1,
                rawHex = frame.rawHex,
                sex = null,
                ageYears = null,
                heightCm = null,
                bmi = null,
                bmiLabel = null,
                bodyFat = null,
                bodyFatLabel = null,
                fatMassKg = null,
                fatVsIdealKg = null,
                water = null,
                waterLabel = null,
                muscleKg = null,
                musclePercent = null,
                boneKg = null,
                boneLabel = null,
                lbmKg = null,
                visceralFat = null,
                visceralLabel = null,
                bmr = null,
                protein = null,
                proteinLabel = null,
                idealWeightKg = null,
                metabolicAge = null,
                bodyType = null,
            ),
            profile,
        )
    }

    fun applyMetrics(entity: MeasurementEntity, profile: UserProfile): MeasurementEntity {
        val date = Instant.ofEpochMilli(entity.measuredAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val age = profile.ageOn(date)
        val metrics = if (profile.sex != null && profile.heightCm != null && age != null) {
            BodyMetrics.compute(profile.sex, age, profile.heightCm, entity.weightKg, entity.impedance)
        } else {
            null
        }
        return entity.copy(
            sex = profile.sex?.name,
            ageYears = age,
            heightCm = profile.heightCm,
            bmi = metrics?.bmi,
            bmiLabel = metrics?.bmiLabel,
            bodyFat = metrics?.bodyFatPercent,
            bodyFatLabel = metrics?.bodyFatLabel,
            fatMassKg = metrics?.fatMassKg,
            fatVsIdealKg = metrics?.fatVsIdealKg,
            water = metrics?.waterPercent,
            waterLabel = metrics?.waterLabel,
            muscleKg = metrics?.muscleKg,
            musclePercent = metrics?.musclePercent,
            boneKg = metrics?.boneKg,
            boneLabel = metrics?.boneLabel,
            lbmKg = metrics?.lbmKg,
            visceralFat = metrics?.visceralFat,
            visceralLabel = metrics?.visceralLabel,
            bmr = metrics?.bmrKcal,
            protein = metrics?.proteinPercent,
            proteinLabel = metrics?.proteinLabel,
            idealWeightKg = metrics?.idealWeightKg,
            metabolicAge = metrics?.metabolicAge,
            bodyType = metrics?.bodyType,
        )
    }
}
