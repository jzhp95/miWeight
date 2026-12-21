package com.miweight.ui

import com.miweight.data.todayWindow
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class WidgetModelTest {
    private val now = Instant.parse("2026-01-01T00:15:00Z")
    private val utc = todayWindow(now, ZoneOffset.UTC)

    @Test fun yesterdayFutureAndZoneChange() {
        val reading = now.minusSeconds(1800).toEpochMilli()
        assertFalse(utc.contains(reading, null))
        assertTrue(todayWindow(now, ZoneId.of("America/New_York")).contains(reading, null))
        assertFalse(utc.contains(now.toEpochMilli() + 1, null))
    }

    @Test fun deleteRestoreAndUnavailable() {
        val at = now.toEpochMilli()
        assertEquals("今天尚未记录", widgetModel(utc.date, utc.contains(at, at)).label)
        assertEquals("今天已记录", widgetModel(utc.date, utc.contains(at, null)).label)
        assertEquals("打开轻衡查看", widgetModel(utc.date, null).label)
    }

    @Test fun onlyDateAndStatus() {
        for (value in listOf(true, false, null)) {
            val model = widgetModel(utc.date, value)
            assertEquals("2026-01-01", model.date)
            for (secret in listOf("kg", "Alice", "备注", "00:15", "70.2")) assertFalse(model.label.contains(secret))
        }
    }
}
