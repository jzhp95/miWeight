package com.miweight.protocol

import com.miweight.ui.theme.MiPalette
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class BodyMetricsTest {
    @Test
    fun matchesPublishedFormulaForReferenceAdult() {
        val result = BodyMetrics.compute(
            sex = Sex.MALE,
            age = 30,
            heightCm = 175.0,
            weightKg = 70.0,
            impedance = 500,
        )
        assertNotNull(result)
        result!!
        assertEquals(22.857, result.bmi, 0.01)
        assertEquals("标准", result.bmiLabel)
        assertEquals(66.5, result.idealWeightKg, 0.01)
        assertEquals(1525.59, result.bmrKcal!!, 0.05)
        assertEquals(9.65, result.visceralFat!!, 0.05)
        assertEquals(19.228, result.bodyFatPercent!!, 0.01)
        assertEquals(55.409, result.waterPercent!!, 0.01)
        assertEquals(2.877, result.boneKg!!, 0.01)
        assertEquals(53.663, result.muscleKg!!, 0.02)
        assertEquals(21.25, result.proteinPercent!!, 0.05)
        assertEquals(26, result.metabolicAge)
        assertEquals("标准", result.bodyType)
    }

    @Test
    fun bmi24Point5UsesTheSameCategoryColorAsOtherStandardResults() {
        val result = BodyMetrics.compute(Sex.MALE, 30, 200.0, 98.0, impedance = null)!!
        assertEquals("标准", result.bmiLabel)
        assertEquals(MiPalette.Normal, MiPalette.bandColor(result.bmi))
    }

    @Test
    fun keepsBmiWhenImpedanceIsMissing() {
        val birthdayAge = LocalDate.of(1996, 1, 1)
        assertEquals(30, java.time.Period.between(birthdayAge, LocalDate.of(2026, 1, 1)).years)
        val result = BodyMetrics.compute(Sex.FEMALE, 30, 165.0, 60.0, impedance = null)!!
        assertEquals(22.039, result.bmi, 0.01)
        assertEquals(null, result.bodyFatPercent)
        assertNotNull(result.bmrKcal)
        assertNotNull(result.visceralFat)
    }
}
