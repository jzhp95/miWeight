package com.miweight.data

internal enum class JournalEvent {
    WriteBackup,
    PublishPending,
    WriteProfile,
    CommitRoom,
    ClearPending,
    BeginRollback,
    RestoreProfile,
    RestoreRoom,
    RemoveMarker,
}

internal data class StoreSnapshot(
    val profile: UserProfile,
    val rows: List<MeasurementEntity>,
    val recalculate: Boolean,
)

internal data class RecoveryOutcome(
    val stored: StoreSnapshot,
    val action: RecoveryAction,
    val startupWrites: Int,
    val pending: Boolean,
    val message: String?,
)

internal fun replayRecovery(
    events: List<JournalEvent>,
    original: StoreSnapshot,
    incoming: StoreSnapshot,
    backupValid: Boolean,
): RecoveryOutcome {
    var profile = original.profile
    var rows = original.rows.toList()
    var recalculate = original.recalculate
    var pending = false
    var backupWritten = false
    for (event in events) {
        when (event) {
            JournalEvent.WriteBackup -> backupWritten = true
            JournalEvent.PublishPending -> if (backupWritten) pending = true
            JournalEvent.WriteProfile -> if (pending) {
                profile = incoming.profile
                recalculate = incoming.recalculate
            }
            JournalEvent.CommitRoom -> if (pending) rows = incoming.rows.toList()
            JournalEvent.ClearPending -> {
                val complete = profile == incoming.profile && rows == incoming.rows && recalculate == incoming.recalculate
                if (pending && complete) pending = false
            }
            JournalEvent.BeginRollback -> Unit
            JournalEvent.RestoreProfile -> if (pending && backupValid && backupWritten) {
                profile = original.profile
                recalculate = original.recalculate
            }
            JournalEvent.RestoreRoom -> if (pending && backupValid && backupWritten) rows = original.rows.toList()
            JournalEvent.RemoveMarker -> {
                val restored = profile == original.profile && rows == original.rows && recalculate == original.recalculate
                if (pending && restored) pending = false
            }
        }
    }
    val backupOk = backupValid && backupWritten
    val action = RecoveryPolicy.action(pending, backupOk)
    var writes = 0
    var message: String? = null
    when (action) {
        RecoveryAction.Proceed -> Unit
        RecoveryAction.RollBack -> {
            profile = original.profile
            rows = original.rows.toList()
            recalculate = original.recalculate
            writes = 2
            pending = false
        }
        RecoveryAction.Block -> {
            writes = 0
            message = RECOVERY_BLOCKED_MESSAGE
        }
    }
    return RecoveryOutcome(StoreSnapshot(profile, rows, recalculate), action, writes, pending, message)
}
