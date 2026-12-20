package com.miweight.ble

import com.miweight.data.MeasurementEntity
import com.miweight.data.MeasurementMapper
import com.miweight.data.UserProfile
import com.miweight.protocol.ScaleFrame
import kotlin.math.abs

internal const val IMPEDANCE_WAIT_MS = 15_000L
private const val REPEAT_WINDOW_MS = 8_000L

internal class CompletedWeighing(
    private val address: String,
    private val weightKg: Double,
    private var lastSeenAt: Long,
    private val measuredAt: Long? = null,
    private var weightOnly: MeasurementEntity? = null,
    private val rawWeight: Int? = weightOnly?.weightRaw,
    private val unit: String? = weightOnly?.unit,
) {
    private val finishedAt = lastSeenAt
    private var steppedOffAt: Long? = null

    fun stepOff(address: String, now: Long): Boolean {
        if (address != this.address) return false
        if (steppedOffAt == null) steppedOffAt = now
        return true
    }

    fun continues(address: String, frame: ScaleFrame, now: Long): Boolean {
        if (address != this.address || frame.removed || frame.weightKg < 1.0) return false
        val difference = abs(frame.weightKg - weightKg)
        if (difference >= 2.0) return false

        val currentTime = frame.measuredAtMillis
        val hasBothTimes = currentTime != null && measuredAt != null
        val sameInstant = hasBothTimes && currentTime == measuredAt
        // The step-off grace interval only applies when identity is uncertain.
        if (sameInstant && frame.stabilized) {
            return if (rawWeight != null) frame.weightRaw == rawWeight && frame.unit.name == unit
            else frame.weightKg == weightKg
        }
        steppedOffAt?.let { offAt ->
            return !hasBothTimes && frame.stabilized && difference < 0.4 && now - offAt < 750L
        }
        if (now - lastSeenAt >= REPEAT_WINDOW_MS) return false
        if (frame.stabilized && hasBothTimes && currentTime != measuredAt && difference >= 0.4) return false
        lastSeenAt = now
        return true
    }

    // Only upgrade a row inserted by this session. Repeated packets may refresh
    // lastSeenAt, but must never extend the window for modifying a saved row.
    fun takeSupplement(address: String, frame: ScaleFrame, now: Long): MeasurementEntity? {
        val saved = weightOnly ?: return null
        if (address != this.address) return null
        if (!frame.shouldPersist(false) || frame.impedance == null) return null
        if (saved.weightRaw != frame.weightRaw || saved.unit != frame.unit.name) return null
        if (frame.measuredAtMillis != measuredAt) return null
        if (steppedOffAt != null && measuredAt == null) return null
        val sameScaleTime = measuredAt != null && frame.measuredAtMillis == measuredAt
        if (sameScaleTime) {
            if (now < finishedAt) return null
        } else if (now - finishedAt !in 0 until REPEAT_WINDOW_MS) {
            return null
        }
        weightOnly = null
        return saved
    }
}

internal fun MeasurementEntity.withLateImpedance(
    saved: MeasurementEntity,
    frame: ScaleFrame,
    profile: UserProfile,
): MeasurementEntity? {
    if (id != saved.id || recordedAt != saved.recordedAt || dedupKey != saved.dedupKey ||
        deviceAddress != saved.deviceAddress || deletedAt != null || impedance != null
    ) return null
    val updated = copy(
        dedupKey = frame.dedupKey(deviceAddress, recordedAt),
        impedance = requireNotNull(frame.impedance),
        control0 = frame.control0,
        control1 = frame.control1,
        rawHex = frame.rawHex,
    )
    return MeasurementMapper.applyMetrics(updated, profile)
}
