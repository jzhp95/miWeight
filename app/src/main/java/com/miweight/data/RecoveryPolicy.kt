package com.miweight.data

internal const val RECOVERY_BLOCKED_MESSAGE = "原始备份损坏或不完整，已停止写入。请重试恢复原数据"
internal const val CLEANUP_BLOCKED_MESSAGE = "数据已恢复，成员选择和提醒尚未重置。请重试完成恢复。"
internal const val RECOVERY_CHECKING = "正在检查上次恢复"

internal enum class RecoveryAction { Proceed, RollBack, Block }

internal object RecoveryPolicy {
    fun action(pending: Boolean, backupValid: Boolean): RecoveryAction = when {
        !pending -> RecoveryAction.Proceed
        backupValid -> RecoveryAction.RollBack
        else -> RecoveryAction.Block
    }
}

internal sealed class StartupPhase {
    data object Checking : StartupPhase()
    data class Blocked(val reason: String, val snapshots: List<String>) : StartupPhase()
    data object Ready : StartupPhase()
}
