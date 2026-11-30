package com.miweight.data

import com.miweight.protocol.BmiBand
import com.miweight.protocol.BodyMetrics
import com.miweight.protocol.ScaleFrame
import com.miweight.protocol.ScaleUnit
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
            ),
            profile,
        )
    }

    internal fun toManualEntity(
        entry: ManualMeasurement,
        profile: UserProfile,
        recordedAt: Long,
    ): MeasurementEntity = applyMetrics(
        MeasurementEntity(
            dedupKey = entry.dedupKey,
            recordedAt = recordedAt,
            measuredAt = entry.measuredAtMillis,
            scaleTimeValid = false,
            deviceAddress = "",
            deviceName = "",
            source = ManualMeasurement.SOURCE,
            rssi = null,
            weightKg = entry.weightKg,
            weightNative = entry.weightKg,
            weightRaw = 0,
            unit = ScaleUnit.KG.name,
            impedance = null,
            stabilized = false,
            control0 = 0,
            control1 = 0,
            rawHex = "",
        ),
        profile,
    )

    fun applyMetrics(entity: MeasurementEntity, profile: UserProfile): MeasurementEntity {
        val date = Instant.ofEpochMilli(entity.measuredAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val age = profile.ageOn(date)
        if (entity.source == ManualMeasurement.SOURCE) {
            val bmi = profile.heightCm?.takeIf { it > 0 }?.let { heightCm ->
                val meters = heightCm / 100.0
                entity.weightKg / (meters * meters)
            }
            return entity.copy(
                sex = profile.sex?.name,
                ageYears = age,
                heightCm = profile.heightCm,
                bmi = bmi,
                bmiLabel = bmi?.let { BmiBand.fromBmi(it).label },
            )
        }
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
