package com.miweight.ble

internal data class SyncProgress(
    val expected: Int? = null,
    val saved: Int = 0,
    val duplicates: Int = 0,
    val rejected: Int = 0,
    val failed: Int = 0,
    val updated: Int = 0,
    val pending: Int = 0,
) {
    val processed get() = saved + updated + duplicates + rejected + failed
    val received get() = processed + pending
    val canConfirm get() = pending == 0 && failed == 0 && rejected == 0 && (expected == null || processed == expected)

    fun summary(): String = buildString {
        append("已接收 $received")
        expected?.let { append(" / $it") }
        append(" 条\n新增 $saved · 更新 $updated · 重复 $duplicates")
        append("\n无效 $rejected · 失败 $failed · 待处理 $pending")
    }
}

internal fun scanRetryDelay(failures: Int): Long? = when (failures) {
    1 -> 2_000L
    2 -> 5_000L
    3 -> 15_000L
    else -> null
}

internal fun reconnectDelay(attempts: Int): Long? = when (attempts) {
    0 -> 1_500L
    1 -> 4_000L
    else -> null
}
