package com.miweight.ui

import com.miweight.ble.*
import org.junit.Assert.*
import org.junit.Test

class DeviceStatusTest {
    @Test fun permissionBeforeBluetoothAndScanning() {
        assertEquals(DeviceAction.Allow, deviceAction(false, false, false, true, false, null))
        assertEquals(DeviceAction.Settings, deviceAction(false, true, true, true, false, null))
        assertEquals(DeviceAction.Enable, deviceAction(true, false, false, false, false, null))
        assertEquals(DeviceAction.Cancel, deviceAction(true, false, true, true, false, null))
    }

    @Test fun diagnosticsNeverEchoUntrustedMessage() {
        val secret = "AA:11:22:33:44:55 75.25kg Alice DEADBEEF"
        val result = SyncLedger().finish(false, false, "断开 $secret")!!
        assertEquals(DeviceAction.Retry, deviceAction(true, false, true, false, true, result))
        val text = diagnosticText("2.5.0", 34, result)
        for (token in secret.split(" ")) assertFalse(text.contains(token))
        assertTrue(text.contains("2.5.0") && text.contains("34") && text.contains("断开"))
    }

    @Test fun cancellationCanRetryWithoutLosingWrites() {
        val ledger = SyncLedger()
        ledger.receive()
        ledger.resolve(Outcome.Inserted)
        val final = ledger.finish(false, true, "")!!
        assertTrue(diagnosticText("2.5.0", 34, final).contains("新增 1"))
        assertEquals(DeviceAction.Retry, deviceAction(true, false, true, false, true, final))
        assertEquals(DeviceAction.Scan, deviceAction(true, false, true, false, false, final))
    }
}
