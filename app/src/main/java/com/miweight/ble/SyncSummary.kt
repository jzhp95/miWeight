package com.miweight.ble

internal enum class Outcome { Inserted, Updated, Duplicate, Invalid, Failed }

internal enum class SyncPhase(val label: String) {
    Connecting("连接中"), Receiving("同步中"), Complete("同步完成"),
    Partial("部分成功"), Cancelled("已停止同步"), Failed("同步失败")
}

internal enum class SyncError(val label: String) {
    None("无"), Timeout("超时"), Disconnected("连接断开"), Permission("权限不足"),
    Invalid("记录无效"), Storage("保存失败"), Cancelled("已取消"), Incomplete("接收不完整"),
    Bluetooth("蓝牙不可用"), Other("通信异常")
}

internal data class SyncSummary(val phase: SyncPhase, val progress: SyncProgress, val error: SyncError = SyncError.None)

// Register counted frames before queued writes. All mutations run on the main dispatcher.
internal class SyncLedger {
    var progress = SyncProgress()
        private set
    private var settled = false
    private var otherFailed = false

    val canReconnect get() = !settled && !otherFailed && progress.received == 0

    fun otherWriteFailed() { otherFailed = true }

    fun canAcknowledge(cancelled: Boolean, foreground: Boolean): Boolean =
        !settled && !cancelled && foreground && !otherFailed && progress.canConfirm

    fun expected(count: Int) { progress = progress.copy(expected = count) }
    fun receive() { progress = progress.copy(pending = progress.pending + 1) }

    fun resolve(outcome: Outcome) {
        check(!settled && progress.pending > 0)
        val p = progress.copy(pending = progress.pending - 1)
        progress = when (outcome) {
            Outcome.Inserted -> p.copy(saved = p.saved + 1)
            Outcome.Updated -> p.copy(updated = p.updated + 1)
            Outcome.Duplicate -> p.copy(duplicates = p.duplicates + 1)
            Outcome.Invalid -> p.copy(rejected = p.rejected + 1)
            Outcome.Failed -> p.copy(failed = p.failed + 1)
        }
    }

    fun finish(success: Boolean, cancelled: Boolean, reason: String): SyncSummary? {
        if (settled || progress.pending != 0) return null
        settled = true
        val error = when {
            cancelled -> SyncError.Cancelled
            otherFailed || progress.failed > 0 -> SyncError.Storage
            progress.rejected > 0 -> SyncError.Invalid
            success && progress.canConfirm -> SyncError.None
            "超时" in reason || "结束信号" in reason -> SyncError.Timeout
            "权限" in reason -> SyncError.Permission
            "断开" in reason || "中断" in reason -> SyncError.Disconnected
            "蓝牙已关闭" in reason -> SyncError.Bluetooth
            !progress.canConfirm || "不完整" in reason -> SyncError.Incomplete
            else -> SyncError.Other
        }
        val phase = when {
            cancelled -> SyncPhase.Cancelled
            error == SyncError.None -> SyncPhase.Complete
            progress.saved + progress.updated > 0 -> SyncPhase.Partial
            else -> SyncPhase.Failed
        }
        return SyncSummary(phase, progress, error)
    }
}
