package com.miweight.data

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class FixtureTest {
    @Test fun mixedFileAndSecondPreview() {
        val csv = requireNotNull(javaClass.getResourceAsStream("/import-mixed.csv"))
            .bufferedReader().use { it.readText() }
        fun preview(rows: List<MeasurementEntity>) = parseCsv(
            csv, Archive(UserProfile(), rows),
            Instant.parse("2026-01-08T04:00:00Z"), ZoneId.of("Asia/Shanghai")
        )
        fun counts(p: ImportPlan) = listOf(p.additions.size, p.duplicates, p.conflicts.size, p.errors.size)
        val first = preview(emptyList())
        assertEquals(listOf(4, 1, 1, 3), counts(first))
        assertEquals(listOf(70.0, 74.0, 71.0, 73.0), first.additions.map { it.weightKg })
        assertEquals("样例,早", first.additions.first().note)
        assertEquals(null, first.additions[1].bodyFat)
        val second = preview(first.additions.mapIndexed { i, row -> row.copy(id = i + 1L) })
        assertEquals(listOf(0, 5, 1, 3), counts(second))
    }
}
