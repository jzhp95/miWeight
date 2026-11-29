package com.miweight.ble

import com.miweight.protocol.ScaleFrame
import kotlin.math.abs

internal class CompletedWeighing(
    private val address: String,
    private val weightKg: Double,
    private var lastSeenAt: Long,
    private val measuredAt: Long? = null,
) {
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
        steppedOffAt?.let { offAt ->
            if (!frame.stabilized || difference >= 0.4) return false
            val gracePeriod = if (hasBothTimes && currentTime == measuredAt) 8_000 else 750
            return (!hasBothTimes || currentTime == measuredAt) && now - offAt < gracePeriod
        }
        if (now - lastSeenAt >= 8_000) return false
        if (frame.stabilized && hasBothTimes && currentTime != measuredAt && difference >= 0.4) return false
        lastSeenAt = now
        return true
    }
}
