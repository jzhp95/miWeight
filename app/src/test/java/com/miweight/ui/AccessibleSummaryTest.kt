package com.miweight.ui

import org.junit.Assert.*
import org.junit.Test

class AccessibleSummaryTest {
    @Test fun missingIsNotZero() {
        assertEquals("体脂暂无", Metric.Fat.spoken(null))
        assertEquals("体重暂无", Metric.Weight.spoken(Double.NaN))
        assertEquals("体脂百分之0.0", Metric.Fat.spoken(0.0))
    }
    @Test fun signsAndUnits() {
        assertEquals("体重下降0.25公斤", Metric.Weight.spoken(-0.25, true))
        assertEquals("体脂上升1.5个百分点", Metric.Fat.spoken(1.5, true))
        assertEquals("水分持平", Metric.Water.spoken(-0.001, true))
    }
}
