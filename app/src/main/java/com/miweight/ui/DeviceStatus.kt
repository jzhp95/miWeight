package com.miweight.ui

import com.miweight.ble.SyncPhase
import com.miweight.ble.SyncSummary

internal enum class DeviceAction(val label: String) {
    Allow("允许访问"), Settings("打开应用设置"), Enable("打开蓝牙"), Cancel("停止同步"),
    Retry("重试同步"), Scan("重新扫描"), Sync("同步秤中记录")
}

internal fun deviceAction(
    permitted: Boolean, blocked: Boolean, enabled: Boolean, running: Boolean,
    online: Boolean, result: SyncSummary?,
): DeviceAction = when {
    !permitted -> if (blocked) DeviceAction.Settings else DeviceAction.Allow
    !enabled -> DeviceAction.Enable
    running -> DeviceAction.Cancel
    !online -> DeviceAction.Scan
    result != null && result.phase != SyncPhase.Complete -> DeviceAction.Retry
    else -> DeviceAction.Sync
}

internal fun diagnosticText(version: String, api: Int, summary: SyncSummary): String =
    "轻衡 $version · Android API $api\n阶段 ${summary.phase.label}\n${summary.progress.summary()}\n错误类别 ${summary.error.label}"
