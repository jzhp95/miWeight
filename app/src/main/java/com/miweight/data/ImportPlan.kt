package com.miweight.data

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlin.math.abs

internal const val REPLACE_CONFIRM = "用文件中的资料和记录替换本机内容"
internal const val CAPACITY_REJECT = "超过 50000 条或 32 MB 上限，已拒绝，未写入"

internal val CSV_SUPPORTED = setOf(
    "测量时间", "体重kg", "体脂率", "阻抗欧姆", "备注", "肌肉量kg", "水分率",
    "骨量kg", "蛋白质", "内脏脂肪", "基础代谢kcal", "标签",
)

internal sealed class FieldCompare {
    data object Payload : FieldCompare()
    data class Csv(val columns: Set<String>) : FieldCompare()
}

internal data class CapacityDecision(val write: Boolean, val reason: String?)

internal fun capacityDecision(
    existing: Int,
    additions: Int,
    encodedBytes: Long,
    replace: Boolean,
    replacementRows: Int,
): CapacityDecision {
    val total = if (replace) replacementRows else existing + additions
    if (total > MAX_ROWS || encodedBytes > MAX_BYTES) return CapacityDecision(false, CAPACITY_REJECT)
    if (!replace && additions == 0) return CapacityDecision(false, null)
    return CapacityDecision(true, null)
}

internal data class ImportPlan(
    val original: Archive,
    val backup: Archive?,
    val additions: List<MeasurementEntity>,
    val duplicates: Int,
    val conflicts: List<String>,
    val errors: List<String>,
    val ignoredColumns: List<String> = emptyList(),
    val target: Long = OWNER,
)

internal fun ImportPlan.invalidatedBy(current: Archive): Boolean = current != original

// A matching key takes precedence. Build the secondary index only on a key miss.
private class ReadingIndex(existing: Collection<MeasurementEntity>) {
    private data class Exact(val second: Long, val weight: Int)
    private data class Bucket(val minute: Long, val tenthKg: Int)
    private val seconds = HashMap<Exact, MeasurementEntity>()
    // Equal instant, weight and origin always have identical proximity. Retain the
    // tie-break winner only, without changing the separate exact-match index.
    private data class Sample(val time: Long, val weight: Double, val origin: String, val address: String)
    private val buckets = HashMap<Bucket, MutableMap<Sample, MeasurementEntity>>()

    init { existing.forEach(::add) }

    private fun exact(row: MeasurementEntity) = Exact(
        Math.floorDiv(row.measuredAt, 1000L),
        BigDecimal.valueOf(row.weightKg).setScale(4, java.math.RoundingMode.HALF_UP).unscaledValue().toInt(),
    )

    fun add(row: MeasurementEntity) {
        seconds.putIfAbsent(exact(row), row)
        val key = Bucket(Math.floorDiv(row.measuredAt, 60000L), (row.weightKg * 10).toInt())
        val samples = buckets.getOrPut(key) { HashMap() }
        val sample = Sample(row.measuredAt, row.weightKg, row.originLabel(), row.deviceAddress)
        val old = samples[sample]
        if (old == null || row.id < old.id || row.id == old.id && row.dedupKey < old.dedupKey) samples[sample] = row
    }

    fun same(row: MeasurementEntity) = seconds[exact(row)]

    fun nearest(row: MeasurementEntity): MeasurementEntity? {
        val minute = Math.floorDiv(row.measuredAt, 60000L)
        val weight = (row.weightKg * 10).toInt()
        // Even the cross-source tolerance (0.051 kg) fits within adjacent buckets.
        val order = compareBy<MeasurementEntity> { abs(it.measuredAt - row.measuredAt) }
            .thenBy { weightDistance(it.weightKg, row.weightKg) }.thenBy { it.id }.thenBy { it.dedupKey }
        var best: MeasurementEntity? = null
        for (m in minute - 2..minute + 2) for (w in weight - 1..weight + 1) {
            val candidates = buckets[Bucket(m, w)] ?: continue
            for (item in candidates.values) {
                if (item.similarTo(row) && (best == null || order.compare(item, best) < 0)) best = item
            }
        }
        return best
    }
}

// The scale clock in the key is stable across time zones. Its last two
// fields are impedance and unit. A late impedance must not create a second reading.
private data class ScaleIdentity(val address: String, val prefix: String, val raw: Int, val unit: String)

private fun MeasurementEntity.scaleIdentity(): ScaleIdentity? {
    if (!scaleTimeValid || source == ManualMeasurement.SOURCE) return null
    val prefix = dedupKey.substringBeforeLast('|').substringBeforeLast('|')
    if (!prefix.startsWith("$deviceAddress|") || !prefix.endsWith("|$weightRaw")) return null
    return ScaleIdentity(deviceAddress, prefix, weightRaw, unit)
}

internal fun planImport(
    original: Archive,
    incoming: List<MeasurementEntity>,
    backup: Archive? = null,
    errors: List<String> = emptyList(),
    compare: FieldCompare = FieldCompare.Payload,
    lines: List<Int> = emptyList(),
    ignoredColumns: List<String> = emptyList(),
    target: Long = OWNER,
): ImportPlan {
    if (backup?.format == FAMILY_VERSION) {
        return ImportPlan(original, backup, emptyList(), 0, emptyList(), emptyList(), target = target)
    }
    val family = original.format == FAMILY_VERSION
    val targetProfile = if (family) {
        requireNotNull(original.members.find { it.member.id == target && it.member.archivedAt == null }).member.profile
    } else original.profile
    val local = original.rows.filter { it.memberId == target }
    val foreign = original.rows.filter { it.memberId != target }.mapTo(HashSet()) { it.dedupKey }
    val physical = HashMap<ScaleIdentity, MeasurementEntity>()
    if (incoming.any { it.scaleTimeValid && it.source != ManualMeasurement.SOURCE }) {
        for (row in original.rows) row.scaleIdentity()?.let { physical[it] = row }
    }
    val keys = local.associateByTo(mutableMapOf()) { it.dedupKey }
    if (family && target == OWNER) {
        // Normalize only in the lookup. Never rewrite the migrated database key.
        for (row in local) if (row.source == ManualMeasurement.SOURCE) {
            keys.putIfAbsent(row.forMember(OWNER).dedupKey, row)
        }
    }
    val lookup by lazy(LazyThreadSafetyMode.NONE) { ReadingIndex(local) }
    val additions = mutableListOf<MeasurementEntity>()
    val conflicts = mutableListOf<String>()
    var duplicates = 0
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
    incoming.forEachIndexed { index, raw ->
        val line = lines.getOrElse(index) { index + 1 }
        val row = if (family) MeasurementMapper.applyMetrics(raw.forMember(target), targetProfile) else raw
        val identity = row.scaleIdentity()
        val prior = identity?.let { physical[it] }
        if (row.dedupKey in foreign || prior != null && prior.memberId != target) {
            conflicts += "第 $line 行 · 已存在同一来源记录，无法重复归属"
            return@forEachIndexed
        }
        val hit = keys[row.dedupKey] ?: prior ?: lookup.same(row)
        if (hit != null) {
            when {
                hit.deletedAt != null && row.deletedAt == null ->
                    conflicts += conflictLine(line, row, "回收站已有", hit, formatter)
                fieldsMatch(if (family && target == OWNER) hit.forMember(OWNER) else hit, row, compare) -> duplicates++
                else -> conflicts += conflictLine(line, row, "字段不一致", hit, formatter)
            }
            return@forEachIndexed
        }
        val near = lookup.nearest(row)
        if (near != null) {
            val reason = if (near.deletedAt != null && row.deletedAt == null) "回收站已有" else "疑似重复或冲突"
            conflicts += conflictLine(line, row, reason, near, formatter)
        } else {
            val stored = row.copy(id = 0)
            additions += stored
            keys[stored.dedupKey] = stored
            if (identity != null) physical[identity] = stored
            lookup.add(stored)
        }
    }
    return ImportPlan(original, backup, additions, duplicates, conflicts, errors, ignoredColumns, target)
}

private fun fieldsMatch(existing: MeasurementEntity, incoming: MeasurementEntity, compare: FieldCompare): Boolean =
    when (compare) {
        FieldCompare.Payload -> existing.copy(id = 0) == incoming.copy(id = 0)
        is FieldCompare.Csv -> csvFieldsMatch(existing, incoming, compare.columns)
    }

private fun csvFieldsMatch(existing: MeasurementEntity, incoming: MeasurementEntity, columns: Set<String>): Boolean {
    if (Math.floorDiv(existing.measuredAt, 1000L) != Math.floorDiv(incoming.measuredAt, 1000L)) return false
    if (csvNumber(existing.weightKg) != csvNumber(incoming.weightKg)) return false
    fun metric(column: String, left: Double?, right: Double?) = column !in columns || csvNumber(left) == csvNumber(right)
    fun text(column: String, left: String?, right: String?) = column !in columns || left.orEmpty() == right.orEmpty()
    return metric("体脂率", existing.bodyFat, incoming.bodyFat) &&
        metric("肌肉量kg", existing.muscleKg, incoming.muscleKg) &&
        metric("水分率", existing.water, incoming.water) &&
        metric("骨量kg", existing.boneKg, incoming.boneKg) &&
        metric("蛋白质", existing.protein, incoming.protein) &&
        metric("内脏脂肪", existing.visceralFat, incoming.visceralFat) &&
        metric("基础代谢kcal", existing.bmr, incoming.bmr) &&
        ( "阻抗欧姆" !in columns || existing.impedance == incoming.impedance ) &&
        text("备注", existing.note, incoming.note) &&
        ("标签" !in columns || existing.tagsMask == incoming.tagsMask)
}

private fun conflictLine(
    line: Int,
    row: MeasurementEntity,
    reason: String,
    near: MeasurementEntity,
    formatter: DateTimeFormatter,
): String {
    val whenText = formatter.format(Instant.ofEpochMilli(row.measuredAt))
    return "第 $line 行 · $whenText · ${row.weightKg} kg，$reason（${near.originLabel()} ${near.weightKg} kg）"
}

private val csvTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)

internal fun parseCsv(text: String, original: Archive, now: Instant, zone: ZoneId, target: Long = OWNER): ImportPlan {
    val records = csvRecords(text.removePrefix("\uFEFF")).iterator()
    require(records.hasNext()) { "CSV 没有表头" }
    val header = records.next().map { it.trim() }
    require(header.distinct().size == header.size && "体重kg" in header && "测量时间" in header) {
        "CSV 需要测量时间和体重kg两列，表头不能重复"
    }
    val columns = header.withIndex().associate { it.value to it.index }
    val rows = mutableListOf<MeasurementEntity>()
    val lineNumbers = mutableListOf<Int>()
    val errors = mutableListOf<String>()
    records.forEachRemaining { cells ->
        val number = rows.size + errors.size + 2
        require(number <= MAX_ROWS + 1) { "CSV 最多支持 50000 条记录" }
        try {
            require(cells.size == header.size) { "列数不匹配" }
            fun field(key: String) = columns[key]?.let { cells[it] }.orEmpty()
            fun metric(key: String, max: Double): Double? {
                val raw = field(key).trim().removeSuffix("%")
                if (raw.isBlank() || raw == "--") return null
                return raw.toDoubleOrNull()?.takeIf { it in 0.0..max }
                    ?: throw IllegalArgumentException("$key 超出范围")
            }
            val date = LocalDateTime.parse(field("测量时间").trim().replace('T', ' '), csvTime)
            require(date.year >= FIRST_YEAR) { "时间超出范围" }
            val kg = metric("体重kg", 250.0) ?: error("缺少体重")
            require(kg >= 1) { "体重过小" }
            val stamp = date.atZone(zone)
            require(stamp.toLocalDateTime() == date && !stamp.toInstant().isAfter(now)) { "测量时间无效或在未来" }
            val ms = stamp.toInstant().toEpochMilli()
            val fat = metric("体脂率", 100.0)
            val note = field("备注").ifBlank { null }
            require((note?.length ?: 0) <= 500) { "备注过长" }
            val tagsMask = if ("标签" !in columns) 0 else RecordTags.parseCell(field("标签"))
            val base = MeasurementEntity(
                dedupKey = "csv|$ms|$kg", recordedAt = now.toEpochMilli(), measuredAt = ms,
                scaleTimeValid = false, deviceAddress = "", deviceName = "CSV 导入",
                source = ManualMeasurement.SOURCE, rssi = null, weightKg = kg, weightNative = kg,
                weightRaw = 0, unit = "KG", impedance = metric("阻抗欧姆", 3000.0)?.also {
                    require(it >= 1 && it % 1 == 0.0) { "阻抗无效" }
                }?.toInt(), stabilized = false, control0 = 0, control1 = 0, rawHex = "", note = note,
                bodyFat = fat, fatMassKg = fat?.let { kg * it / 100 }, lbmKg = fat?.let { kg * (1 - it / 100) },
                muscleKg = metric("肌肉量kg", kg), water = metric("水分率", 100.0),
                boneKg = metric("骨量kg", kg), protein = metric("蛋白质", 100.0),
                visceralFat = metric("内脏脂肪", 100.0), bmr = metric("基础代谢kcal", 20000.0),
                tagsMask = tagsMask,
            )
            rows += if (original.format == FAMILY_VERSION) base else MeasurementMapper.applyMetrics(base, original.profile)
            lineNumbers += number
        } catch (_: java.time.DateTimeException) {
            errors += "第 $number 行 · 时间格式错误"
        } catch (e: IllegalArgumentException) {
            errors += "第 $number 行 · ${e.message}"
        } catch (_: IllegalStateException) {
            errors += "第 $number 行 · 缺少体重"
        }
    }
    val ignored = header.filter { it !in CSV_SUPPORTED }
    return planImport(
        original,
        rows,
        errors = errors,
        compare = FieldCompare.Csv(header.toSet()),
        lines = lineNumbers,
        ignoredColumns = ignored,
        target = target,
    )
}

private fun csvRecords(text: String) = sequence<List<String>> {
    val cells = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var closed = false
    var index = 0
    while (index <= text.length) {
        val c = text.getOrNull(index++) ?: '\n'
        if (quoted) {
            if (c != '"') field.append(c)
            else if (text.getOrNull(index) == '"') {
                field.append('"')
                index++
            } else {
                quoted = false
                closed = true
            }
        } else if (c == ',' || c == '\n' || c == '\r') {
            cells += field.toString()
            require(cells.size <= 128) { "CSV 列数过多" }
            field.clear()
            closed = false
            if (c != ',') {
                if (cells.size != 1 || cells[0].isNotBlank()) yield(cells.toList())
                cells.clear()
            }
        } else {
            require(!closed && (c != '"' || field.isEmpty())) { "CSV 引号格式错误" }
            if (c == '"') quoted = true else field.append(c)
        }
        require(field.length <= 4096) { "CSV 字段过长" }
    }
    require(!quoted) { "CSV 引号未闭合" }
}

internal fun MeasurementEntity.originLabel(): String =
    if (source == ManualMeasurement.SOURCE) deviceName.ifBlank { source } else source

internal fun weightWithin(left: Double, right: Double, toleranceKg: String): Boolean =
    weightDistance(left, right) <= BigDecimal(toleranceKg)

internal fun weightDistance(left: Double, right: Double): BigDecimal =
    BigDecimal.valueOf(left).subtract(BigDecimal.valueOf(right)).abs()

internal fun MeasurementEntity.similarTo(other: MeasurementEntity): Boolean {
    val sameSource = originLabel() == other.originLabel() && deviceAddress == other.deviceAddress
    if (abs(measuredAt - other.measuredAt) > 120_000L) return false
    val tolerance = if (sameSource) 0.005 else 0.051
    return withinTolerance(weightKg, other.weightKg, tolerance)
}

internal fun withinTolerance(left: Double, right: Double, tolerance: Double): Boolean {
    val distance = abs(left - right)
    // Preserve decimal semantics exactly at the threshold.
    if (abs(distance - tolerance) > 1e-10) return distance < tolerance
    return weightWithin(left, right, tolerance.toString())
}

internal fun suspectedDuplicates(
    rows: List<MeasurementEntity>,
    checkpoint: () -> Unit = {},
): List<Pair<MeasurementEntity, MeasurementEntity>> {
    val pairs = mutableListOf<Pair<MeasurementEntity, MeasurementEntity>>()
    var index: WeightRangeIndex? = null
    for (i in rows.indices.reversed()) {
        if (i % 256 == 0) checkpoint()
        val row = rows[i]
        val through = minOf(rows.lastIndex, i + 8)
        var best = -1
        for (j in i + 1..through) {
            if (row.measuredAt - rows[j].measuredAt > 120_000L) break
            if (row.similarTo(rows[j])) {
                best = j
                break
            }
        }
        if (best < 0 && through < rows.lastIndex && row.measuredAt - rows[through + 1].measuredAt <= 120_000L) {
            // Sparse histories and immediate matches never need the secondary index.
            val ranges = index ?: WeightRangeIndex(rows, checkpoint).also { index = it }
            best = ranges.firstMatch(i)
        }
        if (best >= 0) pairs.add(row to rows[best])
    }
    pairs.reverse()
    return pairs
}
