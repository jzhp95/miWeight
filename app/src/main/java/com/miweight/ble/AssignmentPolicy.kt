package com.miweight.ble

import com.miweight.data.*
import kotlin.math.abs

internal fun suggestMember(weight: Double, members: List<MemberEntity>, rows: List<MeasurementEntity>, now: Long): Long? {
    val samples = rows.asSequence().filter {
        it.memberId != null && it.deletedAt == null && it.measuredAt in (now - 30L * 86400000)..now
    }.groupBy { it.memberId }
    return members.filter { member ->
        if (member.archivedAt != null) return@filter false
        val recent = samples[member.id].orEmpty().sortedWith(
            compareByDescending<MeasurementEntity> { it.measuredAt }.thenByDescending { it.id },
        ).take(5).map { it.weightKg }.sorted()
        val n = recent.size
        n >= 3 && abs((recent[(n - 1) / 2] + recent[n / 2]) / 2 - weight) <= 2.0
    }.singleOrNull()?.id
}

internal fun assignReading(row: MeasurementEntity, from: Long?, to: MemberEntity): MeasurementEntity {
    require(row.memberId == from && row.deletedAt == null && from != to.id) { "归属已变化，请刷新" }
    require(row.source != ManualMeasurement.SOURCE && to.archivedAt == null) { "只能将秤记录分配给未归档成员" }
    return MeasurementMapper.applyMetrics(row.copy(memberId = to.id), to.profile)
}
