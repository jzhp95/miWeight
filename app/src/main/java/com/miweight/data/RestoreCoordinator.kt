package com.miweight.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class StaleOperation : CancellationException("恢复期间操作已失效")

/** Every ordinary operation captures its generation before waiting for the storage lock. */
internal class StorageGate {
    private val mutex = Mutex()
    @Volatile var generation = 0L
        private set
    @Volatile var blocked = false
        private set

    suspend fun <T> withLock(operation: suspend () -> T): T {
        val ticket = generation
        if (blocked) throw StaleOperation()
        return mutex.withLock {
            if (blocked || ticket != generation) throw StaleOperation()
            operation()
        }
    }

    // Called only by the lock holder, before releasing a failed replacement.
    fun block() {
        blocked = true
        generation++
    }

    suspend fun recover(operation: suspend (required: Boolean) -> Unit) = mutex.withLock {
        try {
            operation(blocked)
            blocked = false
        } catch (e: Exception) {
            block()
            throw e
        }
    }
}

/** The caller holds the same storage gate during replacement, rollback and startup recovery. */
internal class RestoreCoordinator(
    private val journal: RestoreJournal,
    private val afterCommit: suspend () -> Unit = {},
    private val writeAndVerify: suspend (Archive, Boolean) -> Unit,
) {
    private suspend fun finishReplacement() {
        afterCommit()
        journal.discardBackup()
        journal.finishCleanup()
    }

    suspend fun recover(required: Boolean): RecoveryAction {
        val status = journal.inspect()
        val action = RecoveryPolicy.action(status.pending, status.backupValid)
        when (action) {
            RecoveryAction.Block -> error(RECOVERY_BLOCKED_MESSAGE)
            RecoveryAction.Proceed -> {
                if (journal.needsCleanup()) finishReplacement()
                else check(!required) { RECOVERY_BLOCKED_MESSAGE }
                journal.cleanupIdle()
            }
            RecoveryAction.RollBack -> {
                val (original, flag) = journal.readVerified()
                writeAndVerify(original, flag)
                journal.finishCleanup()
                journal.clearPending()
                journal.discardBackup()
            }
        }
        return action
    }

    suspend fun replace(
        before: Archive,
        recalculate: Boolean,
        incoming: Archive,
        onBlocked: suspend () -> Unit,
    ) = withContext(NonCancellable) {
        var published = false
        try {
            journal.publish(before, recalculate)
            published = true
            writeAndVerify(incoming, false)
            journal.prepareCleanup()
            journal.clearPending()
        } catch (failure: Exception) {
            if (!published && !journal.inspect().pending) throw failure
            try {
                recover(required = true)
            } catch (rollbackFailure: Exception) {
                onBlocked()
                throw IllegalArgumentException(RECOVERY_BLOCKED_MESSAGE, rollbackFailure)
            }
            if (failure is CancellationException) throw failure
            throw IllegalArgumentException("恢复未能完成，已退回原数据", failure)
        }
        try {
            finishReplacement()
        } catch (failure: Exception) {
            onBlocked()
            throw IllegalArgumentException(CLEANUP_BLOCKED_MESSAGE, failure)
        }
    }
}
