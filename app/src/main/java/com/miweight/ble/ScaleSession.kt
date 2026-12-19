package com.miweight.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.miweight.protocol.ScaleFrame
import com.miweight.protocol.ScaleNotify
import com.miweight.protocol.ScaleParser
import com.miweight.protocol.toHexString
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.UUID

@SuppressLint("MissingPermission")
class ScaleSession(
    private val context: Context,
    private val device: BluetoothDevice,
    private val displayName: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onLog(message: String)
        fun onFrame(frame: ScaleFrame, source: String, counted: Boolean = true)
        fun onInfo(info: DeviceInfo)
        fun onProgress(message: String)
        fun onHistoryReady(onStored: (Boolean) -> Unit)
        fun onFinished(message: String)
        fun onFailed(message: String, retryable: Boolean)
        fun onCount(count: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    private val queue: ArrayDeque<Op> = ArrayDeque()
    private val historyBuffer = ByteArrayOutputStream()
    private val weightBuffer = ByteArrayOutputStream()
    private var gatt: BluetoothGatt? = null
    private var historyChar: BluetoothGattCharacteristic? = null
    private var info = DeviceInfo(device.address)
    private var busy = false
    private var finished = false
    private var servicesReady = false
    private var expectedCount: Int? = null
    private var receivedCount = 0
    private var stopReceived = false
    private var idleArmed = false

    private sealed interface Op {
        data object Mtu : Op
        data class Read(val char: BluetoothGattCharacteristic) : Op
        data class Write(
            val char: BluetoothGattCharacteristic,
            val value: ByteArray,
            val startsHistory: Boolean = false,
        ) : Op
        data class Notify(val char: BluetoothGattCharacteristic) : Op
        data class Settle(val delayMs: Long) : Op
        data object Finish : Op
    }

    private val connectTimeout = Runnable {
        if (!servicesReady && !finished) {
            shutdown(false, "连接超时。请踩一下秤点亮屏幕后再试", retryable = true)
        }
    }

    private val sessionTimeout = Runnable {
        shutdown(false, "同步超时，请重试")
    }

    private val idle = Runnable {
        if (expectedCount == 0 && receivedCount == 0 && historyBuffer.size() == 0) {
            shutdown(true, "秤里没有记录")
        } else {
            shutdown(false, "未收到秤的同步结束信号，请重试")
        }
    }

    private val watchdog = Runnable {
        shutdown(false, "蓝牙操作超时，请重试")
    }

    fun start() {
        main.post {
            if (finished) return@post
            listener.onProgress("正在连接 $displayName")
            listener.onLog("连接 ${device.address}")
            main.postDelayed(connectTimeout, 15_000)
            main.postDelayed(sessionTimeout, 120_000)
            try {
                gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                if (gatt == null) shutdown(false, "系统没有接受连接", retryable = true)
            } catch (_: SecurityException) {
                shutdown(false, "没有蓝牙连接权限")
            }
        }
    }

    fun close() {
        main.post {
            if (!finished) shutdown(false, "已停止同步")
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (finished) return@post
                when {
                    newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS -> {
                        listener.onLog("已连接，正在读取服务")
                        try {
                            if (!gatt.discoverServices()) shutdown(false, "无法读取秤的服务")
                        } catch (_: SecurityException) {
                            shutdown(false, "没有蓝牙连接权限")
                        }
                    }
                    newState == BluetoothProfile.STATE_DISCONNECTED -> shutdown(false, gattError(status), retryable = !stopReceived)
                    status != BluetoothGatt.GATT_SUCCESS -> shutdown(false, gattError(status), retryable = !stopReceived)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            main.post {
                if (finished) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    shutdown(false, "读取秤的服务失败", retryable = true)
                    return@post
                }
                servicesReady = true
                main.removeCallbacks(connectTimeout)
                begin(gatt)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            main.post {
                if (queue.firstOrNull() == Op.Mtu) complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            main.post { onRead(characteristic, value, status) }
        }

        @Deprecated("API 33")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT >= 33) return
            val value = characteristic.value?.copyOf()
            main.post { onRead(characteristic, value, status) }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            main.post {
                val writing = queue.firstOrNull() as? Op.Write ?: return@post
                if (writing.char.uuid != characteristic.uuid) return@post
                complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post {
                val notifying = queue.firstOrNull() as? Op.Notify ?: return@post
                if (notifying.char.uuid != descriptor.characteristic.uuid || descriptor.uuid != ScaleIds.CCCD) return@post
                complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            main.post { onNotify(characteristic, value) }
        }

        @Deprecated("API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT >= 33) return
            val value = characteristic.value?.copyOf() ?: return
            main.post { onNotify(characteristic, value) }
        }
    }

    private fun begin(gatt: BluetoothGatt) {
        val body = gatt.getService(ScaleIds.BODY_COMPOSITION)
        val weight = gatt.getService(ScaleIds.WEIGHT_SCALE)
        val service = when {
            body?.getCharacteristic(ScaleIds.HISTORY) != null -> body
            weight?.getCharacteristic(ScaleIds.HISTORY) != null -> weight
            else -> null
        }
        val history = service?.getCharacteristic(ScaleIds.HISTORY)
        if (history == null) {
            shutdown(false, "这台设备没有体脂秤的数据通道")
            return
        }
        historyChar = history
        if (body == null) listener.onLog("没有体脂服务，历史里可能只有体重")
        gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        enqueue(Op.Mtu)
        readIfPresent(gatt.getService(ScaleIds.DEVICE_INFO), ScaleIds.SERIAL)
        readIfPresent(gatt.getService(ScaleIds.DEVICE_INFO), ScaleIds.SOFTWARE)
        readIfPresent(gatt.getService(ScaleIds.DEVICE_INFO), ScaleIds.HARDWARE)
        readIfPresent(gatt.getService(ScaleIds.MI_CONFIG), ScaleIds.BATTERY)
        val clock = body?.getCharacteristic(ScaleIds.CURRENT_TIME)
            ?: weight?.getCharacteristic(ScaleIds.CURRENT_TIME)
        if (clock != null) enqueue(Op.Write(clock, ScaleIds.currentTime()))
        enqueue(Op.Notify(history))
        weight?.getCharacteristic(ScaleIds.WEIGHT_MEASUREMENT)?.let { enqueue(Op.Notify(it)) }
        enqueue(Op.Settle(300))
        enqueue(Op.Write(history, ScaleIds.HISTORY_MAGIC))
        enqueue(Op.Settle(200))
        enqueue(Op.Write(history, ScaleIds.allHistory()))
        enqueue(Op.Write(history, byteArrayOf(0x02), startsHistory = true))
        listener.onProgress("正在读取秤内全部记录")
    }

    private fun readIfPresent(service: android.bluetooth.BluetoothGattService?, uuid: UUID) {
        val char = service?.getCharacteristic(uuid) ?: return
        enqueue(Op.Read(char))
    }

    private fun onRead(characteristic: BluetoothGattCharacteristic, value: ByteArray?, status: Int) {
        val reading = queue.firstOrNull() as? Op.Read ?: return
        if (reading.char.uuid != characteristic.uuid) return
        if (status == BluetoothGatt.GATT_SUCCESS) capture(characteristic.uuid, value)
        complete(status == BluetoothGatt.GATT_SUCCESS)
    }

    private fun onNotify(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        if (finished) return
        if (characteristic.uuid == ScaleIds.WEIGHT_MEASUREMENT) {
            when (val parsed = ScaleParser.parseNotify(value)) {
                is ScaleNotify.Records -> parsed.frames.forEach { frame ->
                    val age = frame.measuredAtMillis?.let { System.currentTimeMillis() - it }
                    if (age != null && age in -120_000..180_000) {
                        listener.onFrame(frame, MeasureSource.LIVE)
                    } else if (frame.shouldPersist(fromHistory = true)) {
                        listener.onFrame(frame, MeasureSource.HISTORY, counted = false)
                    }
                }
                is ScaleNotify.Chunk -> appendLegacyRecords(weightBuffer, parsed.bytes) { frame ->
                    if (frame.shouldPersist(fromHistory = true)) listener.onFrame(frame, MeasureSource.HISTORY, counted = false)
                }
                else -> Unit
            }
            return
        }
        if (characteristic.uuid != ScaleIds.HISTORY || stopReceived) return
        if (idleArmed) armIdle()
        if (value.size <= 8) listener.onLog("通知 ${value.toHexString()}") else listener.onLog("收到 ${value.size} 字节")
        when (val parsed = ScaleParser.parseNotify(value)) {
            ScaleNotify.Stop -> onStop()
            is ScaleNotify.Count -> {
                expectedCount = parsed.count
                listener.onCount(parsed.count)
                listener.onLog("秤里有 ${parsed.count} 条记录")
                listener.onProgress(if (parsed.count == 0) "秤里没有记录" else "正在接收 ${parsed.count} 条")
            }
            is ScaleNotify.Records -> {
                if (historyBuffer.size() > 0) appendChunk(value)
                else parsed.frames.forEach(::receiveHistoryFrame)
            }
            is ScaleNotify.Chunk -> appendChunk(parsed.bytes)
            is ScaleNotify.Ignored -> {
                if (historyBuffer.size() > 0 && value.isNotEmpty()) appendChunk(value)
                else listener.onLog(parsed.reason)
            }
        }
    }

    private fun receiveHistoryFrame(frame: ScaleFrame) {
        receivedCount++
        listener.onFrame(frame, MeasureSource.HISTORY)
    }

    private fun onStop() {
        stopReceived = true
        idleArmed = false
        main.removeCallbacks(idle)
        val expected = expectedCount
        if (historyBuffer.size() > 0 || (expected != null && receivedCount != expected)) {
            shutdown(false, "秤内记录接收不完整，请重试")
            return
        }
        val history = historyChar ?: return shutdown(false, "缺少历史记录通道")

        // Keep the in-flight operation until its callback, then acknowledge the stored history.
        while (queue.size > (if (busy) 1 else 0)) queue.removeLast()
        listener.onHistoryReady { stored ->
            main.post {
                if (finished) return@post
                if (!stored) {
                    shutdown(false, "有历史记录无法保存，请重试")
                    return@post
                }
                enqueue(Op.Write(history, byteArrayOf(0x03)))
                enqueue(Op.Write(history, ScaleIds.stopAck()))
                enqueue(Op.Finish)
            }
        }
    }

    private fun appendChunk(bytes: ByteArray) = appendLegacyRecords(historyBuffer, bytes, ::receiveHistoryFrame)

    private fun appendLegacyRecords(buffer: ByteArrayOutputStream, bytes: ByteArray, onFrame: (ScaleFrame) -> Unit) {
        buffer.write(bytes)
        val buffered = buffer.toByteArray()
        val full = buffered.size / 10 * 10
        for (offset in 0 until full step 10) {
            ScaleParser.parseHistory10(buffered.copyOfRange(offset, offset + 10))?.let(onFrame)
        }
        buffer.reset()
        buffer.write(buffered, full, buffered.size - full)
    }

    private fun capture(uuid: UUID, value: ByteArray?) {
        if (value == null || value.isEmpty()) return
        val text = value.toString(Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }.ifBlank { null }
        info = when (uuid) {
            ScaleIds.SERIAL -> info.copy(serial = text)
            ScaleIds.SOFTWARE -> info.copy(software = text)
            ScaleIds.HARDWARE -> info.copy(hardware = text)
            ScaleIds.BATTERY -> info.copy(batteryPercent = value[0].toInt().and(0xFF).takeIf { it in 0..100 })
            else -> info
        }
        listener.onInfo(info)
    }

    private fun enqueue(op: Op) {
        if (Looper.myLooper() != main.looper) {
            main.post { enqueue(op) }
            return
        }
        if (finished) return
        queue.addLast(op)
        drain()
    }

    private fun drain() {
        if (busy || finished) return
        val op = queue.firstOrNull() ?: return
        val current = gatt
        if (current == null) {
            queue.clear()
            return
        }
        when (op) {
            is Op.Settle -> {
                busy = true
                main.postDelayed({ complete() }, op.delayMs)
                return
            }
            Op.Finish -> {
                queue.removeFirst()
                shutdown(true, "历史同步完成")
                return
            }
            else -> Unit
        }
        busy = true
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, 5_000)
        val started = try {
            startOp(current, op)
        } catch (_: SecurityException) {
            shutdown(false, "没有蓝牙连接权限")
            return
        } catch (_: IllegalStateException) {
            false
        }
        if (!started) complete(success = false)
    }

    private fun startOp(current: BluetoothGatt, op: Op): Boolean {
        return when (op) {
            Op.Mtu -> current.requestMtu(247)
            is Op.Read -> current.readCharacteristic(op.char)
            is Op.Write -> write(current, op.char, op.value)
            is Op.Notify -> enableNotify(current, op.char)
            is Op.Settle, Op.Finish -> false
        }
    }

    private fun write(current: BluetoothGatt, char: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            current.writeCharacteristic(char, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            char.value = value
            current.writeCharacteristic(char)
        }
    }

    private fun enableNotify(current: BluetoothGatt, char: BluetoothGattCharacteristic): Boolean {
        if (!current.setCharacteristicNotification(char, true)) return false
        val descriptor = char.getDescriptor(ScaleIds.CCCD) ?: return false
        val payload = if (char.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        }
        return if (Build.VERSION.SDK_INT >= 33) {
            current.writeDescriptor(descriptor, payload) == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = payload
            current.writeDescriptor(descriptor)
        }
    }

    private fun complete(success: Boolean = true) {
        if (finished || !busy) return
        val op = queue.removeFirst()
        main.removeCallbacks(watchdog)
        busy = false
        if (!success) {
            val required = when (op) {
                is Op.Write -> op.char.uuid == ScaleIds.HISTORY
                is Op.Notify -> op.char.uuid == ScaleIds.HISTORY
                else -> false
            }
            if (required) {
                shutdown(false, "秤拒绝了历史同步请求，请重试")
                return
            }
            listener.onLog("跳过未完成的可选蓝牙操作")
        } else if (op is Op.Write && op.startsHistory && !stopReceived) {
            armIdle()
        }
        drain()
    }

    private fun armIdle() {
        idleArmed = true
        main.removeCallbacks(idle)
        main.postDelayed(idle, 12_000)
    }

    private fun shutdown(success: Boolean, message: String, retryable: Boolean = false) {
        if (finished) return
        finished = true
        main.removeCallbacks(connectTimeout)
        main.removeCallbacks(sessionTimeout)
        main.removeCallbacks(idle)
        main.removeCallbacks(watchdog)
        queue.clear()
        busy = false
        if (success) listener.onFinished(message) else listener.onFailed(message, retryable && receivedCount == 0 && historyBuffer.size() == 0)
        try {
            gatt?.disconnect()
        } catch (_: SecurityException) {
        }
        main.postDelayed({
            try {
                gatt?.close()
            } catch (_: SecurityException) {
            }
            gatt = null
        }, 300)
    }

    private fun gattError(status: Int): String {
        return when (status) {
            133 -> "连接失败。请踩一下秤点亮屏幕，并退出米家或 Zepp Life 后重试"
            8 -> "连接超时。秤可能休眠了，请踩一下再试"
            19 -> "秤断开了连接"
            0 -> "连接已断开"
            else -> "蓝牙错误 $status"
        }
    }
}
