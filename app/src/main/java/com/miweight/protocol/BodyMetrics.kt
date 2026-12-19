package com.miweight.protocol

import kotlin.math.roundToInt

enum class Sex {
    MALE,
    FEMALE,
}

/**
 * 小米体脂秤 2 的单频阻抗估算。
 * 数值与已公开的米家算法移植一致，只作为个人记录，不能当作医学诊断。
 */
data class BodyComposition(
    val bmi: Double,
    val bmiLabel: String,
    val idealWeightKg: Double,
    val bmrKcal: Double?,
    val visceralFat: Double?,
    val visceralLabel: String?,
    val bodyFatPercent: Double?,
    val bodyFatLabel: String?,
    val fatMassKg: Double?,
    val fatVsIdealKg: Double?,
    val waterPercent: Double?,
    val waterLabel: String?,
    val muscleKg: Double?,
    val musclePercent: Double?,
    val boneKg: Double?,
    val boneLabel: String?,
    val lbmKg: Double?,
    val proteinPercent: Double?,
    val proteinLabel: String?,
    val metabolicAge: Int?,
    val bodyType: String?,
)

internal enum class BmiBand(val label: String, val upperExclusive: Double) {
    Underweight("偏瘦", 18.5),
    Standard("标准", 25.0),
    Overweight("偏重", 28.0),
    Obesity("肥胖", 32.0),
    SevereObesity("重度肥胖", Double.POSITIVE_INFINITY);

    companion object {
        fun fromBmi(bmi: Double): BmiBand = entries.firstOrNull { bmi < it.upperExclusive } ?: SevereObesity
    }
}

object BodyMetrics {
    private val bodyTypes = listOf(
        "肥胖",
        "偏胖",
        "壮实",
        "缺乏运动",
        "标准",
        "标准肌肉",
        "偏瘦",
        "苗条",
        "健美",
    )

    fun compute(
        sex: Sex,
        age: Int,
        heightCm: Double,
        weightKg: Double,
        impedance: Int?,
    ): BodyComposition? {
        if (heightCm <= 0.0 || weightKg <= 0.0) return null
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        val ideal = if (sex == Sex.FEMALE) (heightCm - 70.0) * 0.6 else (heightCm - 80.0) * 0.7
        val inRange = age in 10..99 && weightKg in 10.0..200.0 && heightCm in 100.0..220.0
        val bmr = if (inRange) bmr(sex, age, heightCm, weightKg) else null
        val visceral = if (inRange) visceral(sex, age, heightCm, weightKg) else null
        val impedanceOk = inRange && impedance != null && impedance in 1..3000
        val fat = if (impedanceOk) fatPercent(sex, age, heightCm, weightKg, impedance!!) else null
        val water = fat?.let { waterPercent(it) }
        val bone = if (impedanceOk) boneMass(sex, heightCm, weightKg, age, impedance!!) else null
        val muscle = if (fat != null && bone != null) muscleMass(sex, weightKg, fat, bone) else null
        val lbm = fat?.let { weightKg - weightKg * it / 100.0 }
        val protein = if (muscle != null && water != null && weightKg > 0) {
            ((muscle / weightKg) * 100.0 - water).coerceIn(5.0, 32.0)
        } else {
            null
        }
        val metabolic = if (impedanceOk) {
            metabolicAge(sex, age, heightCm, weightKg, impedance!!.toDouble()).roundToInt()
        } else {
            null
        }
        val fatScale = if (inRange) fatScale(sex, age) else null
        val bodyType = if (fat != null && muscle != null && fatScale != null) {
            bodyType(sex, heightCm, fat, muscle, fatScale)
        } else {
            null
        }
        val fatMass = fat?.let { weightKg * it / 100.0 }
        return BodyComposition(
            bmi = bmi,
            bmiLabel = BmiBand.fromBmi(bmi).label,
            idealWeightKg = ideal,
            bmrKcal = bmr,
            visceralFat = visceral,
            visceralLabel = visceral?.let { visceralLabel(it) },
            bodyFatPercent = fat,
            bodyFatLabel = if (fat != null && fatScale != null) fatLabel(fat, fatScale) else null,
            fatMassKg = fatMass,
            fatVsIdealKg = if (fat != null && fatScale != null) {
                weightKg * (fat - fatScale[2]) / 100.0
            } else {
                null
            },
            waterPercent = water,
            waterLabel = water?.let { waterLabel(sex, it) },
            muscleKg = muscle,
            musclePercent = muscle?.let { it / weightKg * 100.0 },
            boneKg = bone,
            boneLabel = bone?.let { boneLabel(sex, weightKg, it) },
            lbmKg = lbm,
            proteinPercent = protein,
            proteinLabel = protein?.let { proteinLabel(it) },
            metabolicAge = metabolic,
            bodyType = bodyType,
        )
    }

    private fun lbmCoefficient(height: Double, weight: Double, age: Int, impedance: Int): Double {
        var lbm = (height * 9.058 / 100.0) * (height / 100.0)
        lbm += weight * 0.32 + 12.226
        lbm -= impedance * 0.0068
        lbm -= age * 0.0542
        return lbm
    }

    private fun fatPercent(sex: Sex, age: Int, height: Double, weight: Double, impedance: Int): Double {
        val constant = when {
            sex == Sex.FEMALE && age <= 49 -> 9.25
            sex == Sex.FEMALE -> 7.25
            else -> 0.8
        }
        val lbm = lbmCoefficient(height, weight, age, impedance)
        var coefficient = 1.0
        if (sex == Sex.MALE && weight < 61) {
            coefficient = 0.98
        } else if (sex == Sex.FEMALE && weight > 60) {
            coefficient = 0.96
            if (height > 160) coefficient *= 1.03
        } else if (sex == Sex.FEMALE && weight < 50) {
            coefficient = 1.02
            if (height > 160) coefficient *= 1.03
        }
        var fat = (1.0 - ((lbm - constant) * coefficient) / weight) * 100.0
        if (fat > 63) fat = 75.0
        return fat.coerceIn(5.0, 75.0)
    }

    private fun waterPercent(fat: Double): Double {
        val water = (100.0 - fat) * 0.7
        val coefficient = if (water <= 50) 1.02 else 0.98
        val capped = if (water * coefficient >= 65) 75.0 else water
        return (capped * coefficient).coerceIn(35.0, 75.0)
    }

    private fun boneMass(sex: Sex, height: Double, weight: Double, age: Int, impedance: Int): Double {
        val lbm = lbmCoefficient(height, weight, age, impedance)
        val base = if (sex == Sex.FEMALE) 0.245691014 else 0.18016894
        var bone = (base - lbm * 0.05158) * -1
        bone += if (bone > 2.2) 0.1 else -0.1
        if (sex == Sex.FEMALE && bone > 5.1) bone = 8.0
        if (sex == Sex.MALE && bone > 5.2) bone = 8.0
        return bone.coerceIn(0.5, 8.0)
    }

    private fun muscleMass(sex: Sex, weight: Double, fat: Double, bone: Double): Double {
        var muscle = weight - fat * 0.01 * weight - bone
        if (sex == Sex.FEMALE && muscle >= 84) muscle = 120.0
        if (sex == Sex.MALE && muscle >= 93.5) muscle = 120.0
        return muscle.coerceIn(10.0, 120.0)
    }

    private fun bmr(sex: Sex, age: Int, height: Double, weight: Double): Double {
        val value = if (sex == Sex.FEMALE) {
            864.6 + weight * 10.2036 - height * 0.39336 - age * 6.204
        } else {
            877.8 + weight * 14.916 - height * 0.726 - age * 8.976
        }
        val capped = when {
            sex == Sex.FEMALE && value > 2996 -> 5000.0
            sex == Sex.MALE && value > 2322 -> 5000.0
            else -> value
        }
        return capped.coerceIn(500.0, 10000.0)
    }

    private fun visceral(sex: Sex, age: Int, height: Double, weight: Double): Double? {
        val value = if (sex == Sex.FEMALE) {
            if (weight > (13 - height * 0.5) * -1) {
                val denominator = height * 1.45 + height * 0.1158 * height - 120
                if (denominator == 0.0) return null
                val sub = weight * 500 / denominator
                (sub - 6) + age * 0.07
            } else {
                val sub = 0.691 + height * -0.0024 + height * -0.0024
                ((height * 0.027 - sub * weight) * -1) + age * 0.07 - age
            }
        } else if (height < weight * 1.6) {
            val sub = (height * 0.4 - height * (height * 0.0826)) * -1
            (weight * 305) / (sub + 48) - 2.9 + age * 0.15
        } else {
            val sub = 0.765 + height * -0.0015
            ((height * 0.143 - weight * sub) * -1) + age * 0.15 - 5.0
        }
        if (!value.isFinite()) return null
        return value.coerceIn(1.0, 50.0)
    }

    private fun metabolicAge(sex: Sex, age: Int, height: Double, weight: Double, impedance: Double): Double {
        val value = if (sex == Sex.FEMALE) {
            height * -1.1165 + weight * 1.5784 + age * 0.4615 + impedance * 0.0415 + 83.2548
        } else {
            height * -0.7471 + weight * 0.9161 + age * 0.4184 + impedance * 0.0517 + 54.2267
        }
        return value.coerceIn(15.0, 80.0)
    }

    private fun fatScale(sex: Sex, age: Int): DoubleArray {
        val table = listOf(
            0 to 11,
            12 to 13,
            14 to 15,
            16 to 17,
            18 to 39,
            40 to 59,
            60 to 100,
        )
        val female = arrayOf(
            doubleArrayOf(12.0, 21.0, 30.0, 34.0),
            doubleArrayOf(15.0, 24.0, 33.0, 37.0),
            doubleArrayOf(18.0, 27.0, 36.0, 40.0),
            doubleArrayOf(20.0, 28.0, 37.0, 41.0),
            doubleArrayOf(21.0, 28.0, 35.0, 40.0),
            doubleArrayOf(22.0, 29.0, 36.0, 41.0),
            doubleArrayOf(23.0, 30.0, 37.0, 42.0),
        )
        val male = arrayOf(
            doubleArrayOf(7.0, 16.0, 25.0, 30.0),
            doubleArrayOf(7.0, 16.0, 25.0, 30.0),
            doubleArrayOf(7.0, 16.0, 25.0, 30.0),
            doubleArrayOf(7.0, 16.0, 25.0, 30.0),
            doubleArrayOf(11.0, 17.0, 22.0, 27.0),
            doubleArrayOf(12.0, 18.0, 23.0, 28.0),
            doubleArrayOf(14.0, 20.0, 25.0, 30.0),
        )
        val index = table.indexOfFirst { age in it.first..it.second }.coerceAtLeast(0)
        return if (sex == Sex.FEMALE) female[index] else male[index]
    }

    private fun muscleScale(sex: Sex, height: Double): DoubleArray {
        val rows = if (sex == Sex.FEMALE) {
            listOf(160.0 to doubleArrayOf(36.5, 42.6), 150.0 to doubleArrayOf(32.9, 37.6), 0.0 to doubleArrayOf(29.1, 34.8))
        } else {
            listOf(170.0 to doubleArrayOf(49.4, 59.5), 160.0 to doubleArrayOf(44.0, 52.5), 0.0 to doubleArrayOf(38.5, 46.6))
        }
        return rows.first { height >= it.first }.second
    }

    private fun bodyType(sex: Sex, height: Double, fat: Double, muscle: Double, fatScale: DoubleArray): String {
        val factor = when {
            fat > fatScale[2] -> 0
            fat < fatScale[1] -> 2
            else -> 1
        }
        val muscleScale = muscleScale(sex, height)
        val index = when {
            muscle > muscleScale[1] -> 2 + factor * 3
            muscle < muscleScale[0] -> factor * 3
            else -> 1 + factor * 3
        }
        return bodyTypes.getOrElse(index) { "标准" }
    }

    private fun fatLabel(fat: Double, scale: DoubleArray): String = when {
        fat < scale[1] -> "偏低"
        fat <= scale[2] -> "标准"
        fat <= scale[3] -> "偏高"
        else -> "过高"
    }

    internal fun waterRange(sex: Sex) = if (sex == Sex.MALE) 55.0..65.1 else 45.0..60.1

    internal fun fatRange(sex: Sex, age: Int): ClosedFloatingPointRange<Double> =
        fatScale(sex, age).let { it[1]..it[2] }

    internal fun muscleRange(sex: Sex, height: Double): ClosedFloatingPointRange<Double> =
        muscleScale(sex, height).let { it[0]..it[1] }

    private fun waterLabel(sex: Sex, water: Double): String {
        val range = waterRange(sex)
        val low = range.start
        val high = range.endInclusive
        return when {
            water < low -> "偏低"
            water <= high -> "标准"
            else -> "偏高"
        }
    }

    private fun visceralLabel(value: Double): String = when {
        value < 10 -> "标准"
        value < 15 -> "偏高"
        else -> "过高"
    }

    private fun boneLabel(sex: Sex, weight: Double, bone: Double): String {
        val scale = if (sex == Sex.FEMALE) {
            when {
                weight >= 60 -> doubleArrayOf(1.8, 3.9)
                weight >= 45 -> doubleArrayOf(1.5, 3.8)
                else -> doubleArrayOf(1.3, 3.6)
            }
        } else {
            when {
                weight >= 75 -> doubleArrayOf(2.0, 4.2)
                weight >= 60 -> doubleArrayOf(1.9, 4.1)
                else -> doubleArrayOf(1.6, 3.9)
            }
        }
        return when {
            bone < scale[0] -> "偏低"
            bone <= scale[1] -> "标准"
            else -> "偏高"
        }
    }

    private fun proteinLabel(protein: Double): String = when {
        protein < 16 -> "偏低"
        protein <= 20 -> "标准"
        else -> "偏高"
    }
}
