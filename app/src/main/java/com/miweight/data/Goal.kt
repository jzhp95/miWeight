package com.miweight.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

internal const val GOAL_REACHED = "已达到"
internal const val GOAL_NO_CURRENT = "暂无记录"
internal const val GOAL_ADJUST_DATE = "已超过目标日期，请调整日期"
internal const val GOAL_PRECISION = "目标最多保留两位小数"
internal const val GOAL_RANGE = "目标需要在 1.00 到 250.00 公斤之间"
internal const val GOAL_SAME_START = "目标不能等于起点"
internal const val GOAL_DATE = "目标日期需要晚于设置当天"
internal const val GOAL_DIRECTION = "更换增重或减重方向需要先结束，再重新建立"
internal const val GOAL_CHANGED = "目标已变化，请载入并核对最新目标后再编辑"
internal const val GOAL_REVIEW = "最新体重已变化，请核对后再保存"
internal const val GOAL_EMPTY_HISTORY = "先称重或补录一条记录"
internal const val GOAL_DATE_INVALID = "目标日期无效，请结束或更正"
internal const val MERGE_KEEPS_GOAL = "合并保留本机体重目标。"
internal const val REPLACE_CLEARS_GOAL = "完整替换将清空本机体重目标。"
internal const val REPLACE_USES_FILE_GOAL = "完整替换将改用文件中的体重目标。"

@Entity(tableName = "weight_goal")
data class Goal(
    val startAt: Long,
    val startCentiKg: Int,
    val targetCentiKg: Int,
    val deadlineEpochDay: Long? = null,
    @PrimaryKey @androidx.room.ColumnInfo(name = "memberId") val id: Long = 1,
)

internal data class GoalProgress(
    val percent: Int?,
    val fraction: BigDecimal?,
    val remainingKg: BigDecimal?,
    val reached: Boolean,
    val expired: Boolean,
    val label: String,
    val deadlineHint: String?,
    val barDescription: String,
)

internal val GOAL_YEARS = 1900..2100

internal fun epochDayOrNull(day: Long?): LocalDate? =
    day?.let { runCatching { LocalDate.ofEpochDay(it) }.getOrNull() }?.takeIf { it.year in GOAL_YEARS }

internal fun formatEpochDay(day: Long?): String = when (day) {
    null -> "未设置日期"
    else -> epochDayOrNull(day)?.toString() ?: "日期无效"
}

internal fun reviewActionLabel(centiKg: Int?): String =
    if (centiKg == null) "核对最新体重" else "核对最新体重 ${formatCentiKg(centiKg)} kg"

internal fun Goal.progress(currentCentiKg: Int?, today: LocalDate): GoalProgress {
    val deadline = epochDayOrNull(deadlineEpochDay)
    val invalidDate = deadlineEpochDay != null && deadline == null
    val expired = deadline != null && today.isAfter(deadline)
    if (currentCentiKg == null) {
        return GoalProgress(
            percent = null,
            fraction = null,
            remainingKg = null,
            reached = false,
            expired = expired,
            label = GOAL_NO_CURRENT,
            deadlineHint = if (invalidDate) GOAL_DATE_INVALID else null,
            barDescription = GOAL_NO_CURRENT,
        )
    }
    val span = targetCentiKg - startCentiKg
    if (span == 0) {
        return GoalProgress(
            percent = null,
            fraction = null,
            remainingKg = null,
            reached = false,
            expired = expired,
            label = GOAL_NO_CURRENT,
            deadlineHint = GOAL_DATE_INVALID,
            barDescription = GOAL_NO_CURRENT,
        )
    }
    val raw = BigDecimal.valueOf((currentCentiKg - startCentiKg).toLong())
        .multiply(BigDecimal.valueOf(100))
        .divide(BigDecimal.valueOf(span.toLong()), 0, RoundingMode.HALF_UP)
        .toInt()
    val reached = if (targetCentiKg < startCentiKg) currentCentiKg <= targetCentiKg else currentCentiKg >= targetCentiKg
    val percent = if (reached) 100 else raw.coerceIn(0, 99)
    val fraction = BigDecimal.valueOf(percent.toLong()).movePointLeft(2).setScale(2)
    val remaining = if (reached) {
        BigDecimal.ZERO.setScale(2)
    } else {
        BigDecimal.valueOf((targetCentiKg - currentCentiKg).toLong()).abs()
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
    }
    return GoalProgress(
        percent = percent,
        fraction = fraction,
        remainingKg = remaining,
        reached = reached,
        expired = expired,
        label = if (reached) GOAL_REACHED else "距目标 ${remaining.toPlainString()} kg",
        deadlineHint = when {
            invalidDate -> GOAL_DATE_INVALID
            expired && !reached -> GOAL_ADJUST_DATE
            else -> null
        },
        barDescription = if (reached) GOAL_REACHED else "进度 $percent%",
    )
}

private val targetFormat = Regex("[0-9]+(?:[.,][0-9]{1,2})?")

internal fun parseGoalTarget(text: String, startCentiKg: Int): Int {
    val trimmed = text.trim()
    require(targetFormat.matches(trimmed)) { GOAL_PRECISION }
    val value = trimmed.replace(',', '.').toBigDecimal()
    require(value >= BigDecimal.ONE && value <= BigDecimal.valueOf(250)) { GOAL_RANGE }
    val centi = value.movePointRight(2).intValueExact()
    require(centi != startCentiKg) { GOAL_SAME_START }
    return centi
}

internal fun validateGoalDate(deadline: LocalDate?, createdOn: LocalDate) {
    if (deadline == null) return
    require(deadline.year in GOAL_YEARS) { GOAL_DATE_INVALID }
    require(deadline.isAfter(createdOn)) { GOAL_DATE }
}

internal fun Double.toCentiKg(): Int =
    BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).movePointRight(2).intValueExact()

internal fun formatCentiKg(centi: Int): String =
    BigDecimal.valueOf(centi.toLong()).movePointLeft(2).setScale(2).toPlainString()

internal fun Goal.createdOn(zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate()

internal fun latestReading(rows: Iterable<MeasurementEntity>, now: Instant): MeasurementEntity? =
    rows.filter { it.deletedAt == null && it.measuredAt <= now.toEpochMilli() }
        .maxWithOrNull(compareBy({ it.measuredAt }, { it.id }))

/** First non-future row of a list already ordered by measuredAt DESC, id DESC. */
internal fun firstCurrent(rows: List<MeasurementEntity>, nowMillis: Long): MeasurementEntity? {
    for (row in rows) {
        if (row.deletedAt != null) continue
        if (row.measuredAt <= nowMillis) return row
    }
    return null
}

internal data class ConfirmedReading(val id: Long, val measuredAt: Long, val centiKg: Int)

internal fun MeasurementEntity.confirmedReading(): ConfirmedReading? =
    if (deletedAt != null) null else ConfirmedReading(id, measuredAt, weightKg.toCentiKg())

internal fun readingsMatch(confirmed: ConfirmedReading?, latest: MeasurementEntity?): Boolean =
    confirmed == latest?.confirmedReading()

internal fun goalsEqual(left: Goal?, right: Goal?): Boolean {
    if (left == null || right == null) return left == right
    return left.startAt == right.startAt &&
        left.startCentiKg == right.startCentiKg &&
        left.targetCentiKg == right.targetCentiKg &&
        left.deadlineEpochDay == right.deadlineEpochDay
}

internal fun Goal.checkNumbers() {
    require(startCentiKg in 100..25000 && targetCentiKg in 100..25000 && startCentiKg != targetCentiKg) {
        "备份中的体重目标无效"
    }
}

// QINGHENG/2 stores an instant but no creation zone. Reject only deadlines
// impossible even on the earliest civil date (UTC-12), independent of the reader.
private fun Goal.earliestCreationDay() = createdOn(ZoneOffset.ofHours(-12))

internal fun validateGoalDeadline(day: Long?, existing: Goal?, now: Instant, zone: ZoneId) {
    if (day == null) return
    val deadline = requireNotNull(epochDayOrNull(day)) { GOAL_DATE_INVALID }
    val created = when {
        existing == null -> now.atZone(zone).toLocalDate()
        existing.deadlineEpochDay == day -> existing.earliestCreationDay()
        else -> existing.createdOn(zone)
    }
    validateGoalDate(deadline, created)
}

internal fun Goal.checkArchiveShape() {
    checkNumbers()
    if (deadlineEpochDay == null) return
    val deadline = epochDayOrNull(deadlineEpochDay)
    require(deadline != null && deadline.isAfter(earliestCreationDay())) { "备份中的体重目标无效" }
}

internal fun Goal.checkArchiveSchedule(now: Instant) {
    checkArchiveShape()
    require(startAt <= now.toEpochMilli()) { "备份中的体重目标无效" }
}

internal fun goalAfterImport(local: Goal?, incoming: Goal?, replace: Boolean): Goal? =
    if (replace) incoming else local

internal fun goalTransferNote(replace: Boolean, incoming: Goal?): String = when {
    !replace -> MERGE_KEEPS_GOAL
    incoming == null -> REPLACE_CLEARS_GOAL
    else -> REPLACE_USES_FILE_GOAL
}

internal fun finishGoal(confirmed: Boolean, goal: Goal?, measurementIds: List<Long>): Pair<Goal?, List<Long>> =
    (if (confirmed) null else goal) to measurementIds

internal fun resolveGoalWrite(
    existing: Goal?,
    proposed: Goal,
    latest: MeasurementEntity?,
    now: Instant,
    zone: ZoneId,
    confirmed: ConfirmedReading? = null,
    baseline: Goal? = existing,
): Goal {
    proposed.checkNumbers()
    require(goalsEqual(existing, baseline)) { GOAL_CHANGED }
    require(readingsMatch(confirmed, latest)) { GOAL_REVIEW }
    validateGoalDeadline(proposed.deadlineEpochDay, existing, now, zone)
    if (existing == null) {
        require(latest != null && latest.deletedAt == null && latest.measuredAt <= now.toEpochMilli()) {
            GOAL_EMPTY_HISTORY
        }
        require(proposed.startCentiKg == latest.weightKg.toCentiKg()) { GOAL_REVIEW }
        return proposed.copy(id = 1, startAt = now.toEpochMilli())
    }
    require(proposed.startAt == existing.startAt && proposed.startCentiKg == existing.startCentiKg) {
        "起点保持为设置时的体重"
    }
    val existingLoss = existing.targetCentiKg < existing.startCentiKg
    val proposedLoss = proposed.targetCentiKg < proposed.startCentiKg
    require(existingLoss == proposedLoss) { GOAL_DIRECTION }
    return proposed.copy(id = existing.id)
}
