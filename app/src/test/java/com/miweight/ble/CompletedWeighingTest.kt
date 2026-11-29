package com.miweight.ble

import com.miweight.protocol.ScaleParser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedWeighingTest {
    @Test
    fun repeatsStayInTheCompletedWeighingWhileTheScaleKeepsSending() {
        val completed = CompletedWeighing("scale", 70.0, 0)
        assertTrue(completed.continues("scale", frame(70), 6_000))
        assertTrue(completed.continues("scale", frame(70), 12_000))
    }

    @Test
    fun steppingOffEndsTheCompletedWeighing() {
        val completed = CompletedWeighing("scale", 70.0, 0)
        assertFalse(completed.continues("scale", frame(70, control = 0xA0), 100))
    }

    @Test
    fun stableReadingFromAnotherWeighingIsAcceptedWithoutAStepOffPacket() {
        val completed = CompletedWeighing("scale", 70.0, 0)
        assertFalse(completed.continues("scale", frame(80), 1_000))
    }

    @Test
    fun sameWeightAfterTheScaleGoesQuietStartsANewWeighing() {
        val completed = CompletedWeighing("scale", 70.0, 0)
        assertFalse(completed.continues("scale", frame(70), 9_000))
    }

    @Test
    fun delayedBroadcastAfterStepOffIsIgnoredButAnotherReadingCanStart() {
        val completed = CompletedWeighing("scale", 70.0, 0)
        assertTrue(completed.stepOff("scale", 1_000))
        assertTrue(completed.continues("scale", frame(70), 1_100))
        assertFalse(completed.continues("scale", frame(70), 2_000))
    }

    private fun frame(kg: Int, control: Int = 0x20) = ScaleParser.parseV2(
        byteArrayOf(
            0x02, control.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0,
            (kg * 200).toByte(), (kg * 200 shr 8).toByte(),
        ),
    )!!
}
