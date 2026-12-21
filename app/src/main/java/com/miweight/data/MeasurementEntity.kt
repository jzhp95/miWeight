package com.miweight.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "measurements",
    indices = [Index(value = ["dedupKey"], unique = true), Index(value = ["memberId", "deletedAt", "measuredAt"])],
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
    val sex: String? = null,
    val ageYears: Int? = null,
    val heightCm: Double? = null,
    val bmi: Double? = null,
    val bmiLabel: String? = null,
    val bodyFat: Double? = null,
    val bodyFatLabel: String? = null,
    val fatMassKg: Double? = null,
    val fatVsIdealKg: Double? = null,
    val water: Double? = null,
    val waterLabel: String? = null,
    val muscleKg: Double? = null,
    val musclePercent: Double? = null,
    val boneKg: Double? = null,
    val boneLabel: String? = null,
    val lbmKg: Double? = null,
    val visceralFat: Double? = null,
    val visceralLabel: String? = null,
    val bmr: Double? = null,
    val protein: Double? = null,
    val proteinLabel: String? = null,
    val idealWeightKg: Double? = null,
    val metabolicAge: Int? = null,
    val bodyType: String? = null,
    val note: String? = null,
    val deletedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val tagsMask: Int = 0,
    @ColumnInfo(defaultValue = "1") val memberId: Long? = 1L,
)
