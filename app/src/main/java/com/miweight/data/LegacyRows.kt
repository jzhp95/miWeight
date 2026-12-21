package com.miweight.data

import android.database.Cursor

// Read v1 before either ALTER TABLE runs. Room 2 rows, including note and deletedAt, use storedMeasurement.
internal fun Cursor.legacyRow() = MeasurementEntity(
    id = getColumnIndexOrThrow("id").let { getLong(it) },
    dedupKey = getColumnIndexOrThrow("dedupKey").let { getString(it) },
    recordedAt = getColumnIndexOrThrow("recordedAt").let { getLong(it) },
    measuredAt = getColumnIndexOrThrow("measuredAt").let { getLong(it) },
    scaleTimeValid = getColumnIndexOrThrow("scaleTimeValid").let { getInt(it) != 0 },
    deviceAddress = getColumnIndexOrThrow("deviceAddress").let { getString(it) },
    deviceName = getColumnIndexOrThrow("deviceName").let { getString(it) },
    source = getColumnIndexOrThrow("source").let { getString(it) },
    rssi = getColumnIndexOrThrow("rssi").let { if (isNull(it)) null else getInt(it) },
    weightKg = getColumnIndexOrThrow("weightKg").let { getDouble(it) },
    weightNative = getColumnIndexOrThrow("weightNative").let { getDouble(it) },
    weightRaw = getColumnIndexOrThrow("weightRaw").let { getInt(it) },
    unit = getColumnIndexOrThrow("unit").let { getString(it) },
    impedance = getColumnIndexOrThrow("impedance").let { if (isNull(it)) null else getInt(it) },
    stabilized = getColumnIndexOrThrow("stabilized").let { getInt(it) != 0 },
    control0 = getColumnIndexOrThrow("control0").let { getInt(it) },
    control1 = getColumnIndexOrThrow("control1").let { getInt(it) },
    rawHex = getColumnIndexOrThrow("rawHex").let { getString(it) },
    sex = getColumnIndexOrThrow("sex").let { if (isNull(it)) null else getString(it) },
    ageYears = getColumnIndexOrThrow("ageYears").let { if (isNull(it)) null else getInt(it) },
    heightCm = getColumnIndexOrThrow("heightCm").let { if (isNull(it)) null else getDouble(it) },
    bmi = getColumnIndexOrThrow("bmi").let { if (isNull(it)) null else getDouble(it) },
    bmiLabel = getColumnIndexOrThrow("bmiLabel").let { if (isNull(it)) null else getString(it) },
    bodyFat = getColumnIndexOrThrow("bodyFat").let { if (isNull(it)) null else getDouble(it) },
    bodyFatLabel = getColumnIndexOrThrow("bodyFatLabel").let { if (isNull(it)) null else getString(it) },
    fatMassKg = getColumnIndexOrThrow("fatMassKg").let { if (isNull(it)) null else getDouble(it) },
    fatVsIdealKg = getColumnIndexOrThrow("fatVsIdealKg").let { if (isNull(it)) null else getDouble(it) },
    water = getColumnIndexOrThrow("water").let { if (isNull(it)) null else getDouble(it) },
    waterLabel = getColumnIndexOrThrow("waterLabel").let { if (isNull(it)) null else getString(it) },
    muscleKg = getColumnIndexOrThrow("muscleKg").let { if (isNull(it)) null else getDouble(it) },
    musclePercent = getColumnIndexOrThrow("musclePercent").let { if (isNull(it)) null else getDouble(it) },
    boneKg = getColumnIndexOrThrow("boneKg").let { if (isNull(it)) null else getDouble(it) },
    boneLabel = getColumnIndexOrThrow("boneLabel").let { if (isNull(it)) null else getString(it) },
    lbmKg = getColumnIndexOrThrow("lbmKg").let { if (isNull(it)) null else getDouble(it) },
    visceralFat = getColumnIndexOrThrow("visceralFat").let { if (isNull(it)) null else getDouble(it) },
    visceralLabel = getColumnIndexOrThrow("visceralLabel").let { if (isNull(it)) null else getString(it) },
    bmr = getColumnIndexOrThrow("bmr").let { if (isNull(it)) null else getDouble(it) },
    protein = getColumnIndexOrThrow("protein").let { if (isNull(it)) null else getDouble(it) },
    proteinLabel = getColumnIndexOrThrow("proteinLabel").let { if (isNull(it)) null else getString(it) },
    idealWeightKg = getColumnIndexOrThrow("idealWeightKg").let { if (isNull(it)) null else getDouble(it) },
    metabolicAge = getColumnIndexOrThrow("metabolicAge").let { if (isNull(it)) null else getInt(it) },
    bodyType = getColumnIndexOrThrow("bodyType").let { if (isNull(it)) null else getString(it) },
)

internal fun Cursor.storedMeasurement(): MeasurementEntity {
    fun index(name: String) = getColumnIndexOrThrow(name)
    fun text(name: String): String? = index(name).let { if (isNull(it)) null else getString(it) }
    fun longOrNull(name: String): Long? = index(name).let { if (isNull(it)) null else getLong(it) }
    fun intOrNull(name: String): Int? = index(name).let { if (isNull(it)) null else getInt(it) }
    fun doubleOrNull(name: String): Double? = index(name).let { if (isNull(it)) null else getDouble(it) }
    return MeasurementEntity(
        id = getLong(index("id")),
        dedupKey = getString(index("dedupKey")),
        recordedAt = getLong(index("recordedAt")),
        measuredAt = getLong(index("measuredAt")),
        scaleTimeValid = getInt(index("scaleTimeValid")) != 0,
        deviceAddress = getString(index("deviceAddress")),
        deviceName = getString(index("deviceName")),
        source = getString(index("source")),
        rssi = intOrNull("rssi"),
        weightKg = getDouble(index("weightKg")),
        weightNative = getDouble(index("weightNative")),
        weightRaw = getInt(index("weightRaw")),
        unit = getString(index("unit")),
        impedance = intOrNull("impedance"),
        stabilized = getInt(index("stabilized")) != 0,
        control0 = getInt(index("control0")),
        control1 = getInt(index("control1")),
        rawHex = getString(index("rawHex")),
        sex = text("sex"),
        ageYears = intOrNull("ageYears"),
        heightCm = doubleOrNull("heightCm"),
        bmi = doubleOrNull("bmi"),
        bmiLabel = text("bmiLabel"),
        bodyFat = doubleOrNull("bodyFat"),
        bodyFatLabel = text("bodyFatLabel"),
        fatMassKg = doubleOrNull("fatMassKg"),
        fatVsIdealKg = doubleOrNull("fatVsIdealKg"),
        water = doubleOrNull("water"),
        waterLabel = text("waterLabel"),
        muscleKg = doubleOrNull("muscleKg"),
        musclePercent = doubleOrNull("musclePercent"),
        boneKg = doubleOrNull("boneKg"),
        boneLabel = text("boneLabel"),
        lbmKg = doubleOrNull("lbmKg"),
        visceralFat = doubleOrNull("visceralFat"),
        visceralLabel = text("visceralLabel"),
        bmr = doubleOrNull("bmr"),
        protein = doubleOrNull("protein"),
        proteinLabel = text("proteinLabel"),
        idealWeightKg = doubleOrNull("idealWeightKg"),
        metabolicAge = intOrNull("metabolicAge"),
        bodyType = text("bodyType"),
        note = text("note"),
        deletedAt = longOrNull("deletedAt"),
        tagsMask = getColumnIndex("tagsMask").let { if (it < 0 || isNull(it)) 0 else getInt(it) },
    )
}

internal fun Cursor.storedGoal() = Goal(
    startAt = getLong(getColumnIndexOrThrow("startAt")),
    startCentiKg = getInt(getColumnIndexOrThrow("startCentiKg")),
    targetCentiKg = getInt(getColumnIndexOrThrow("targetCentiKg")),
    deadlineEpochDay = getColumnIndexOrThrow("deadlineEpochDay").let { if (isNull(it)) null else getLong(it) },
)

// Only for a verified rollback on the old schema, before adding memberId.
internal fun MeasurementEntity.legacyValues(version: Int) = android.content.ContentValues().apply {
    put("id", this@legacyValues.id)
    put("dedupKey", this@legacyValues.dedupKey)
    put("recordedAt", this@legacyValues.recordedAt)
    put("measuredAt", this@legacyValues.measuredAt)
    put("scaleTimeValid", this@legacyValues.scaleTimeValid)
    put("deviceAddress", this@legacyValues.deviceAddress)
    put("deviceName", this@legacyValues.deviceName)
    put("source", this@legacyValues.source)
    put("rssi", this@legacyValues.rssi)
    put("weightKg", this@legacyValues.weightKg)
    put("weightNative", this@legacyValues.weightNative)
    put("weightRaw", this@legacyValues.weightRaw)
    put("unit", this@legacyValues.unit)
    put("impedance", this@legacyValues.impedance)
    put("stabilized", this@legacyValues.stabilized)
    put("control0", this@legacyValues.control0)
    put("control1", this@legacyValues.control1)
    put("rawHex", this@legacyValues.rawHex)
    put("sex", this@legacyValues.sex)
    put("ageYears", this@legacyValues.ageYears)
    put("heightCm", this@legacyValues.heightCm)
    put("bmi", this@legacyValues.bmi)
    put("bmiLabel", this@legacyValues.bmiLabel)
    put("bodyFat", this@legacyValues.bodyFat)
    put("bodyFatLabel", this@legacyValues.bodyFatLabel)
    put("fatMassKg", this@legacyValues.fatMassKg)
    put("fatVsIdealKg", this@legacyValues.fatVsIdealKg)
    put("water", this@legacyValues.water)
    put("waterLabel", this@legacyValues.waterLabel)
    put("muscleKg", this@legacyValues.muscleKg)
    put("musclePercent", this@legacyValues.musclePercent)
    put("boneKg", this@legacyValues.boneKg)
    put("boneLabel", this@legacyValues.boneLabel)
    put("lbmKg", this@legacyValues.lbmKg)
    put("visceralFat", this@legacyValues.visceralFat)
    put("visceralLabel", this@legacyValues.visceralLabel)
    put("bmr", this@legacyValues.bmr)
    put("protein", this@legacyValues.protein)
    put("proteinLabel", this@legacyValues.proteinLabel)
    put("idealWeightKg", this@legacyValues.idealWeightKg)
    put("metabolicAge", this@legacyValues.metabolicAge)
    put("bodyType", this@legacyValues.bodyType)
    put("note", this@legacyValues.note)
    put("deletedAt", this@legacyValues.deletedAt)
    if (version >= 4) put("tagsMask", this@legacyValues.tagsMask)
}
