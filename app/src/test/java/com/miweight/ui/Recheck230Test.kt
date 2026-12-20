package com.miweight.ui

import com.miweight.data.MeasurementEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class Recheck230Test {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val day = LocalDate.of(2024, 2, 1)
    private val now = Instant.parse("2024-03-10T12:00:00Z")
    private val feb = defaultWindow(ReportPeriod.Month, LocalDate.of(2024, 3, 10))

    @Test fun closedFebruaryIncludesWholeJanuary() {
        val rows = listOf(1, 2, 31).map { weigh(it.toLong(), day.minusMonths(1).withDayOfMonth(it), 70.0) } +
            (1..3).map { weigh(40L + it, day.withDayOfMonth(it), 71.0) }
        val r = buildReport(rows, feb, Metric.Weight, null, now, shanghai)
        assertEquals(LocalDate.of(2024, 1, 31), r.comparison.through)
        assertEquals(3, r.previousValidCount)
        assertEquals(1.0, r.delta!!, 0.0001)
    }

    @Test fun openMarchClipsComparison() {
        val open = pageWindow(feb, 1, LocalDate.of(2024, 3, 10))!!
        assertEquals(day.plusDays(9), comparisonWindow(open).through)
    }

    @Test fun rejectUnpageableRoute() {
        assertNull(resolveReportWindow(null, null, "Month", LocalDate.MIN.toEpochDay(), day))
    }

    @Test fun decimalHalfUpAtDayBoundary() {
        val rows = listOf(weigh(1, day, 70.07), weigh(2, day, 70.08))
        val r = buildReport(rows, feb, Metric.Weight, null, now, shanghai)
        assertEquals("70.08", r.dayAverage!!.roundedPlain(2))
    }

    @Test fun continuousDaysStayConnectedAfterDrawingReduction() {
        val all = List(5000) { DailyPoint(day.plusDays(it.toLong()), 70.0, 1, 70.0) }
        val drawn = dailySegments(all).flatMap { downsample(it, 500) }
        assertTrue(drawn.size < all.size)
        assertEquals(1, dailySegments(drawn).size)
    }

    @Test fun smoothPeakSurvives() {
        val rows = List(500) { weigh(it + 1L, day.plusDays(it.toLong()), if (it == 0) 89.0 else 70.0) }
        val points = dailyStats(rows, Metric.Weight, null, day, day.plusDays(499), now.plusSeconds(600L*86400), shanghai).points
        val peak = points.mapNotNull { it.smooth }.max()
        assertTrue(downsample(points, 10).any { it.smooth == peak })
    }

    @Test fun futureInSameDayNotInOriginalSummary() {
        val today = LocalDate.of(2024, 3, 10)
        val rows = listOf(weigh(1, today, 90.0).copy(measuredAt = now.toEpochMilli()+1000), weigh(2, today, 70.0))
        assertEquals(70.0, rows.trend(Metric.Weight, Period.Week, today, now = now, zone = shanghai).average!!, 0.0)
    }

    @Test fun sameTimestampAfterSilenceCannotProduceAnotherRecord() {
        val weight = com.miweight.protocol.ScaleParser.parseV2(byteArrayOf(
            2, 0x24, 0xE8.toByte(), 7, 2, 1, 8, 0, 0, 0, 0, 0x30, 0x36
        ))!!
        val late = weight.copy(control1 = 0x26, impedance = 500)
        val completed = com.miweight.ble.CompletedWeighing("scale", weight.weightKg, 15000L, weight.measuredAtMillis)
        assertTrue(late.shouldPersist(false))
        val duplicate = completed.continues("scale", late, 23001L) ||
            weight.dedupKey("scale", 15000L) == late.dedupKey("scale", 23001L)
        assertTrue(duplicate)
    }

    @Test fun profileReportWork() {
        for (n in listOf(0, 1, 500, 50000)) {
            val rows = List(n) {
                weigh(it + 1L, day.minusDays((it % 1000).toLong()), 70.0, 21.0).copy(water = 55.0, muscleKg = 45.0)
            }
            val times = List(5) {
                val start = System.nanoTime()
                val result = aggregateReports(rows, feb, null, now, shanghai)
                val elapsed = System.nanoTime() - start
                for (report in result.reports.values) assertEquals((n + 999) / 1000, report.validCount)
                elapsed / 1_000_000.0
            }
            println("rows=$n medianMs=${times.sorted()[2]}")
        }
    }

    private val timed = com.miweight.protocol.ScaleParser.parseV2(byteArrayOf(
        2, 0x24, 0xE8.toByte(), 7, 2, 1, 8, 0, 0, 0, 0, 0x30, 0x36
    ))!!
    private val late = timed.copy(control1 = 0x26, impedance = 500)
    private fun session() = com.miweight.ble.CompletedWeighing(
        "scale", timed.weightKg, 15_000L, timed.measuredAtMillis,
        com.miweight.data.MeasurementMapper.toEntity(timed, com.miweight.data.UserProfile(),
            "test", "scale", "test", -55, timed.measuredAtMillis!!).copy(id=7)
    )

    @Test fun afterStepOffAndSilenceMustNotInsertAgain() {
        val c = session()
        assertTrue(c.stepOff("scale", 15_100))
        assertTrue(late.shouldPersist(false))
        assertTrue(c.continues("scale", late, 23_101) ||
            timed.dedupKey("scale", 15_000) == late.dedupKey("scale", 23_101))
    }

    @Test fun lateUpgradeBeforeStepOff() {
        val c = session()
        assertTrue(c.continues("scale", late, 23_101))
        assertEquals(7L, c.takeSupplement("scale", late, 23_101)!!.id)
        assertNull(c.takeSupplement("scale", late, 23_102))
    }

    @Test fun bundleAgreesWithDirectReport() {
        val rows = List(120) { weigh(it + 1L, day.minusDays(60).plusDays(it.toLong()), 70.03, 20.1) }
        for (part in listOf(null, DayPart.Morning, DayPart.Evening)) {
            val b = aggregateReports(rows, feb, part, now, shanghai)
            Metric.entries.forEach {
                assertEquals(buildReport(rows, feb, it, part, now, shanghai), b.reports[it])
            }
        }
    }

    @Test fun overlapTimerAtSecondOccurrence() {
        val zone = ZoneId.of("America/New_York")
        val instant = Instant.parse("2024-11-03T06:30:00Z")
        val local = instant.atZone(zone).toLocalDateTime()
        val expected = Duration.between(instant, local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()).toMillis()
        assertEquals(expected, millisUntilNextLocalDay(instant, zone))
    }

    @Test fun smoothCurveKeepsEachRealGap() {
        val points = List(1000) { DailyPoint(day.plusDays((it + if (it >= 500) 5 else 0).toLong()), 70.0, 1, 70.0) }
        val drawn = dailySegments(points).flatMap { downsample(it, 50) }
        assertEquals(2, dailySegments(drawn).size)
        assertEquals(2, smoothSegments(drawn).size)
    }

    @Test fun recordAveragesAgree() {
        val rows = listOf(weigh(1, day, 70.07), weigh(2, day, 70.08))
        val daily = dailyStats(rows, Metric.Weight, null, day, day, now, shanghai)
        val old = rows.trend(Metric.Weight, Period.Week, day, now = now, zone = shanghai)
        assertEquals(daily.recordAverage!!.roundedPlain(2), old.average!!.roundedPlain(2))
    }
    @Test fun distinctRawWeightAfterSilenceCannotBeSilentlyDropped() {
        val c = session()
        val other = com.miweight.protocol.ScaleParser.parseV2(byteArrayOf(
            2, 0x26, 0xE8.toByte(), 7, 2, 1, 8, 0, 0, 0xF4.toByte(), 1, 0x58, 0x36
        ))!!
        assertTrue(other.shouldPersist(false))
        assertFalse(c.continues("scale", other, 23_101))
        assertNull(c.takeSupplement("scale", other, 23_101))
    }

    @Test fun timeZoneChangeDoesNotMakeFutureClockValid() {
        val wall = Instant.parse("2026-12-20T01:00:00Z")
        val previous = wall.atZone(shanghai).toLocalDateTime()
        val snapshot = previous.atZone(ZoneOffset.UTC).toInstant()
        assertTrue(snapshot.isAfter(wall))
        assertEquals(wall, readingTime(wall, ZoneOffset.UTC).toInstant())
        assertEquals(wall, readingTime(wall, shanghai).toInstant())
    }

    @Test fun readFailureCancelsOldComputationAndRetryUsesFreshRows() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val published = mutableListOf<ReportBundle>()
        val request = flowOf(ReportRequest(feb, shanghai))
        val broken = flow {
            emit(listOf(weigh(1, day, 70.0)))
            started.await()
            throw java.io.IOException("read failed")
        }
        withTimeout(5000) {
            try {
                collectReports(broken, request, { _, _, _ ->
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }) { published.add(it) }
                fail("read failure must reach the retry handler")
            } catch (_: java.io.IOException) {
                cancelled.await()
            }
            assertTrue(published.isEmpty())
            collectReports(flowOf(listOf(weigh(2, day, 71.0))), request, { rows, range, zone ->
                aggregateReports(rows, range, null, now, zone)
            }) { published.add(it) }
            val result = published.single()
            assertEquals(71.0, result.reports.getValue(Metric.Weight).dayAverage!!, 0.0)
            assertEquals(2L, participating(result.rows, day, Metric.Weight, null, result.now, result.zone).single().id)
        }
    }

    @Test fun timedSupplementWorksAcrossStepOffBoundary() {
        for (elapsed in listOf(7999L, 8000L, 8001L, 180001L)) {
            val c = session()
            c.stepOff("scale", 15_100L)
            assertTrue(c.continues("scale", late, 15_100L + elapsed))
            assertEquals(7L, c.takeSupplement("scale", late, 15_100L + elapsed)!!.id)
            assertNull(c.takeSupplement("scale", late, 15_100L + elapsed))
        }
    }

    @Test fun persistedIdentityCoversOldAndNewKeysButNotDifferentWeight() {
        val prefix = timed.measurementPrefix("scale", 0)
        for (packet in listOf(timed, late, late.copy(impedance = 3000))) {
            val key = packet.dedupKey("scale", 42)
            assertTrue(key >= prefix && key < prefix + ":")
        }
        assertEquals("scale|2024-2-1 8:0:0|13872|-1|KG", timed.dedupKey("scale", 0))
        assertNotEquals(prefix, timed.copy(weightRaw = timed.weightRaw + 1).measurementPrefix("scale", 0))
    }

    private fun weigh(id: Long, date: LocalDate, kg: Double, fat: Double? = null) = MeasurementEntity(
        id = id,
        dedupKey = "report|$id",
        recordedAt = date.atTime(8, 0).atZone(shanghai).toInstant().toEpochMilli(),
        measuredAt = date.atTime(8, 0).atZone(shanghai).toInstant().toEpochMilli(),
        scaleTimeValid = false,
        deviceAddress = "",
        deviceName = "",
        source = "手动补录",
        rssi = null,
        weightKg = kg,
        weightNative = kg,
        weightRaw = 0,
        unit = "KG",
        impedance = null,
        stabilized = false,
        control0 = 0,
        control1 = 0,
        rawHex = "",
        bodyFat = fat,
    )
}
