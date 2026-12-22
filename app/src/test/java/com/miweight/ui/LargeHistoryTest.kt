package com.miweight.ui

import com.miweight.data.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class LargeHistoryTest {
    private val base = oldFamilySample().rows.last()
    private val now = Instant.parse("2026-12-01T18:00:00Z")
    private val zone = ZoneOffset.UTC
    private val today = now.atZone(zone).toLocalDate()
    private fun rows(kind: String, count: Int) = List(count) { i ->
        base.copy(id = (count - i).toLong(), measuredAt = now.toEpochMilli() -
            if (kind == "dense") 0L else i * 21600000L,
            weightKg = 65.0 + (i % 7) / 100.0, bodyFat = if (kind == "missing") null else 20.0)
    }

    @Test fun matchesReference() {
        for (kind in listOf("regular", "dense", "missing")) {
            val data = rows(kind, 200)
            assertEquals(data.filter { it.bodyFat == null }, data.filterHistory(HistoryQuery(hasFat = false), zone))
            val expected = data.mapIndexedNotNull { i, r ->
                data.drop(i + 1).firstOrNull { r.similarTo(it) }?.let { r to it }
            }
            assertEquals(expected, suspectedDuplicates(data))
            val trend = data.trend(Metric.Weight, Period.All, today, now = now, zone = zone)
            assertEquals(data.distinctBy { it.measuredAt.localDay(zone) to it.measuredAt.dayPart(zone) }
                .reversed().map { it.weightKg }, trend.points.map { it.value })
            assertEquals(data.map { it.weightKg }.average(), trend.average!!, 1e-8)
        }
    }

    @Test fun keepExtremesAcrossGaps() {
        val values = List(2000) { i -> DailyPoint(today.plusDays(2L*i), when(i) {
            100 -> 48.0
            101 -> 90.0
            else -> 65.0
        }, 1, null) }
        val plot = dailyPlot(values, 10, false)
        assertTrue(plot.size <= 40)
        assertTrue(plot.none { it.joined })
        assertEquals(48.0, plot.minOf { it.average }, 0.0)
        assertEquals(90.0, plot.maxOf { it.average }, 0.0)
    }

    @Test fun sameSecondAndWeightRetainFirstDifferentSource() {
        val data = List(50000) { i ->
            base.copy(id = 50000L - i, weightKg = if (i == 0) 65.04 else 65.0,
                source = if (i == 40000) "历史" else "广播")
        }
        val pairs = suspectedDuplicates(data)
        assertEquals(data[40000], pairs.first().second)
        assertEquals(49999, pairs.size)
        val candidate = data.first().copy(dedupKey = "incoming")
        val plan = planImport(Archive(UserProfile(), data.drop(1)), listOf(candidate))
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.additions.isEmpty())
    }

    @Test fun cancelledWorkStopsBeforePublishing() {
        val data = rows("regular", 1000)
        val stop = { throw java.util.concurrent.CancellationException() }
        assertThrows(java.util.concurrent.CancellationException::class.java) { data.filterHistory(HistoryQuery(), zone, stop) }
        assertThrows(java.util.concurrent.CancellationException::class.java) { suspectedDuplicates(data, stop) }
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            data.trend(Metric.Weight, Period.All, today, now = now, zone = zone, checkpoint = stop)
        }
    }

    @Test fun benchmark() {
        for (kind in listOf("regular", "dense", "missing")) {
            val data = rows(kind, 50000)
            val query = HistoryQuery(hasFat = kind != "missing")
            val timings = List(3) { mutableListOf<Long>() }
            var plotted = 0
            var peak = 0L
            repeat(13) { round ->
                val a = System.nanoTime()
                val filtered = data.filterHistory(query, zone)
                val b = System.nanoTime()
                val trend = data.trend(Metric.Weight, Period.All, today, now = now, zone = zone)
                val c = System.nanoTime()
                val duplicates = suspectedDuplicates(data)
                val d = System.nanoTime()
                if (round >= 3) listOf(b-a,c-b,d-c).forEachIndexed { i, n -> timings[i].add(n) }
                peak = maxOf(peak, Runtime.getRuntime().run { totalMemory() - freeMemory() })
                assertEquals(data, filtered)
                assertEquals(65.0, trend.low)
                assertEquals(65.06, trend.high)
                assertEquals(if (kind == "dense") 49993 else 0, duplicates.size)
                assertTrue(trend.points.zipWithNext().all { it.first.date <= it.second.date })
                plotted = trend.sampledReadings(320).size
                assertTrue(plotted <= 320 * 4 * 2)
            }
            println("BENCH $kind points=$plotted heap=$peak")
            timings.forEach { println("BENCH ns=" + it.joinToString(",")) }
        }
    }
}
