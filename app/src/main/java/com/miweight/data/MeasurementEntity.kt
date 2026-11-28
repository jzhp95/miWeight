package com.miweight.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "measurements",
    indices = [Index(value = ["dedupKey"], unique = true)],
)
data class MeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dedupKey: String,
    val recordedAt: Long,
    val measuredAt: Long,
    val scaleTimeValid: Boolean,
    val deviceAddress: String,
    val deviceName: String,
    val source: String,
    val rssi: Int?,
    val weightKg: Double,
    val weightNative: Double,
    val weightRaw: Int,
    val unit: String,
    val impedance: Int?,
    val stabilized: Boolean,
    val control0: Int,
    val control1: Int,
    val rawHex: String,
    val sex: String?,
    val ageYears: Int?,
    val heightCm: Double?,
    val bmi: Double?,
    val bmiLabel: String?,
    val bodyFat: Double?,
    val bodyFatLabel: String?,
    val fatMassKg: Double?,
    val fatVsIdealKg: Double?,
    val water: Double?,
    val waterLabel: String?,
    val muscleKg: Double?,
    val musclePercent: Double?,
    val boneKg: Double?,
    val boneLabel: String?,
    val lbmKg: Double?,
    val visceralFat: Double?,
    val visceralLabel: String?,
    val bmr: Double?,
    val protein: Double?,
    val proteinLabel: String?,
    val idealWeightKg: Double?,
    val metabolicAge: Int?,
    val bodyType: String?,
)
