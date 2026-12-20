package com.miweight.ui

import com.miweight.data.*
import java.io.ByteArrayOutputStream
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

class Acceptance240Test {
    private val now = Instant.parse("2026-06-10T08:00:00Z")
    private val zone = ZoneOffset.UTC
    private val profile = UserProfile()
    private fun row(id: Long, kg: String, note: String) = MeasurementMapper.toManualEntity(
        ManualMeasurement.parse(kg, LocalDateTime.of(2026, 6, id.toInt(), 8, 0), now, zone),
        profile, now.toEpochMilli()
    ).copy(id = id, note = note)
    private val first = row(1, "70", "PRIVATE_NEEDLE").copy(tagsMask = 16, bodyFat = 20.0)
    private val second = row(2, "71", "OTHER_PRIVATE")
    private val all = listOf(second, first)
    private val query = HistoryQuery(keyword = "needle", requiredMask = 16)
    private fun filteredExport(scope: CsvScope) {
        val selected = all.filterHistory(query, zone)
        assertEquals(listOf(first), selected)
        val gate = HistoryResults()
        gate.publish(gate.begin(query)!!, selected)
        val snapshot = gate.snapshot(selected, ZoneId.systemDefault())!!
        val csv = verifiedExport(snapshot.rows, snapshot.currentRows(all), scope)
        assertEquals(renderCsv(selected, scope), csv)
        assertFalse(csv.contains("OTHER_PRIVATE"))
    }
    @Test fun filteredFull() = filteredExport(CsvScope.Full)
    @Test fun filteredSummary() = filteredExport(CsvScope.Summary)
    @Test fun unfilteredAndChangedRecords() {
        assertEquals(renderCsv(all.reversed(), CsvScope.Full), verifiedExport(all, all, CsvScope.Full))
        assertThrows(IllegalArgumentException::class.java) {
            verifiedExport(all, listOf(second, first.copy(tagsMask = 0)), CsvScope.Full)
        }
    }
    @Test fun cannotShareOldRowsDuringDebounce() {
        val gate = HistoryResults()
        gate.publish(gate.begin(HistoryQuery())!!, all)
        val stale = gate.begin(query)!!
        assertNull(gate.snapshot(all, ZoneId.systemDefault()))
        val next = gate.begin(query.copy(keyword = "unknown"))!!
        assertFalse(gate.publish(stale, listOf(first)))
        gate.publish(next, emptyList())
        assertNull(gate.snapshot(all, ZoneId.systemDefault()))
        assertNull(gate.snapshot(emptyList(), ZoneId.systemDefault()))
    }
    @Test fun changedFilterMembershipRequiresConfirmation() {
        val snapshot = HistoryExport(listOf(first), query, ZoneId.systemDefault())
        for (active in listOf(
            listOf(second.copy(tagsMask = 16, note = "needle")),
            listOf(first.copy(deletedAt = now.toEpochMilli())),
            listOf(first.copy(note = "changed needle")),
            listOf(first.copy(tagsMask = 0)),
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                verifiedExport(snapshot.rows, snapshot.currentRows(active), CsvScope.Full)
            }
        }
        val other = if (ZoneId.systemDefault() == zone) ZoneId.of("Asia/Shanghai") else zone
        assertThrows(IllegalArgumentException::class.java) { snapshot.copy(zone = other).currentRows(all) }
    }
    @Test fun compareStatesDistinguishFailureAndDeletion() = runBlocking {
        val failed = comparisonStates(flow { throw java.io.IOException() }).toList()
        assertEquals(listOf(CompareState.Failed), failed)
        assertEquals(listOf(CompareState.Ready(compareRecords(first, second)), CompareState.Missing),
            comparisonStates(flowOf(all, listOf(first))).toList())
    }
    @Test fun summaryAndCompareArePrivate() {
        val text = renderCsv(all, CsvScope.Summary) + comparisonShare(compareRecords(second,first), zone).text
        for (secret in listOf("PRIVATE_NEEDLE", "OTHER_PRIVATE", "经期")) assertFalse(text.contains(secret))
    }
    @Test fun percentVisibleWhenOneSideMissing() {
        val line = comparisonText(compareRecords(first, second), zone).lines().first { it.startsWith("体脂") }
        assertTrue(line, line.contains("%"))
    }
    @Test fun compareSelectedReportMetric() {
        val window = defaultWindow(ReportPeriod.Month, LocalDate.of(2026,7,1))
        val bundle = aggregateReports(all, window, null, now, zone)
        for (selected in Metric.entries) {
            val preview = bundle.shareText(selected)
            assertTrue(preview.contains(selected.title))
            assertEquals(reportShareText(window, bundle.reports.getValue(selected)), preview)
        }
    }
    @Test fun allTagMasksRoundTripAndRejectInvalid() {
        for (mask in 0..63) {
            if (mask and 3 == 3) {
                assertThrows(IllegalArgumentException::class.java) { RecordTags.checked(mask) }
                continue
            }
            val tagged = first.copy(tagsMask = mask)
            val csv = renderCsv(listOf(tagged), CsvScope.Full)
            val plan = parseCsv(csv, Archive(profile, emptyList()), now, ZoneId.systemDefault())
            assertEquals(mask, plan.additions.single().tagsMask)
            val archive = Archive(profile, listOf(tagged))
            val bytes = ByteArrayOutputStream().also { ArchiveCodec.write(archive,it) }
            assertEquals(archive, ArchiveCodec.read(bytes.toByteArray().inputStream(), now))
        }
    }
    @Test fun corruptMaskRejectedOnDecode() {
        val out = ByteArrayOutputStream()
        ArchiveCodec.write(Archive(profile,listOf(first)), out)
        val bytes = java.util.zip.GZIPInputStream(out.toByteArray().inputStream()).readBytes()
        for (mask in listOf(3,64,-1)) {
            java.nio.ByteBuffer.wrap(bytes, bytes.size-5,4).putInt(mask)
            val compressed = ByteArrayOutputStream()
            java.util.zip.GZIPOutputStream(compressed).use { it.write(bytes) }
            assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.read(compressed.toByteArray().inputStream(), now) }
        }
    }
    @Test fun v2AtLimitMustRemainRestorable() {
        val rows = List(1024) { second.copy(id=it+1L,dedupKey="k$it",rawHex="A".repeat(32000)) }
        val base = Archive(profile, rows)
        val pad = MAX_BYTES - ArchiveCodec.uncompressedSize(base).toInt() + 4*rows.size
        val full = base.copy(rows = rows.mapIndexed { i,r ->
            r.copy(rawHex=r.rawHex+"B".repeat(pad/1024 + if(i<pad%1024) 1 else 0))
        })
        val bytes = ByteArrayOutputStream()
        ArchiveCodec.writeSnapshot(full, bytes, ARCHIVE_VERSION_V2)
        val old = ArchiveCodec.read(bytes.toByteArray().inputStream(),now)
        val size = ArchiveCodec.encodedSize(old)
        assertEquals(MAX_BYTES.toLong(), size)
        assertTrue(ArchiveCodec.uncompressedSize(old) > MAX_BYTES)
        assertTrue(capacityDecision(0,0,size,true,old.rows.size).write)
        val current = old.copy(format = ARCHIVE_VERSION)
        val portable = current.copy(format = ArchiveCodec.portableVersion(current))
        val out = ByteArrayOutputStream()
        ArchiveCodec.write(portable, out)
        assertEquals(old, ArchiveCodec.read(out.toByteArray().inputStream(), now))
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveCodec.portableVersion(current.copy(rows = current.rows.map { it.copy(tagsMask = 4) }))
        }
    }
    @Test fun profileHistory() {
        for (n in listOf(0,1,500,50000)) {
            val rows = List(n) { first.copy(id=it+1L) }
            val ms = List(5) {
                val start = System.nanoTime()
                val result = rows.filterHistory(query, zone)
                assertEquals(n, result.size)
                if (n > 0) assertEquals(n.toLong(), result.first().id)
                (System.nanoTime()-start)/1000000.0
            }
            println("rows="+n+" medianMs="+ms.sorted()[2])
        }
    }

    @Test fun queryChangesNotifyComposeWhenResultIsIdentical() {
        val gate = HistoryResults()
        gate.begin(HistoryQuery())
        var changes = 0
        val observer = androidx.compose.runtime.snapshots.SnapshotStateObserver { it() }
        observer.start()
        try {
            observer.observeReads(Any(), { changes++ }) { gate.query.keyword }
            gate.begin(HistoryQuery(keyword = "N"))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            assertTrue(changes > 0)
        } finally { observer.stop() }
    }
    @Test fun taggingExistingManualEntryPreservesSeconds() {
        val dt = LocalDateTime.of(2026, 6, 2, 8, 0, 42)
        val old = MeasurementMapper.toManualEntity(ManualMeasurement.parse("71",dt,now,zone),profile,now.toEpochMilli())
        val selected = dt.withSecond(0)
        assertFalse(unchangedReading(old, dt, "72", selected))
        assertFalse(unchangedReading(old, dt, "71", selected.plusMinutes(1)))
        val fromEditor = if (unchangedReading(old, dt, "71", selected)) null
            else ManualMeasurement.parse("71", selected, now, zone)
        val updated = old.applyingEdit(fromEditor,profile,null,1)
        assertEquals(old.measuredAt,updated.measuredAt)
        assertEquals(old.dedupKey,updated.dedupKey)
    }
    @Test fun rejectOversizedNoteOnExternalImport() {
        val archive = Archive(profile,listOf(first.copy(note = "X".repeat(501))))
        assertThrows(IllegalArgumentException::class.java) {
            val out = ByteArrayOutputStream()
            ArchiveCodec.write(archive, out)
            ArchiveCodec.read(out.toByteArray().inputStream(),now)
        }
    }
    @Test fun csvAndScaleOnlyChangeAnnotations() {
        for (row in listOf(first.copy(deviceName="CSV 导入"), first.copy(source="广播", deviceName="scale"))) {
            assertEquals(row.copy(note="new",tagsMask=4),row.applyingEdit(null,profile,"new",4))
        }
    }
}
