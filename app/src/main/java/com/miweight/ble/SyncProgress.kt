package com.miweight.ble

internal data class SyncProgress(
    val expected: Int? = null,
    val saved: Int = 0,
    val duplicates: Int = 0,
    val rejected: Int = 0,
    val failed: Int = 0,
) {
    val processed get() = saved + duplicates + rejected + failed
    val canConfirm get() = failed == 0 && rejected == 0 && (expected == null || processed == expected)

    fun summary(): String = buildString {
        append("已处理 $processed")
        expected?.let { append(" / $it") }
        append(" 条\n新增 $saved · 重复 $duplicates")
        if (rejected > 0) append(" · 异常 $rejected")
        if (failed > 0) append(" · 失败 $failed")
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
