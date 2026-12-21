package com.miweight.ble

internal const val DEVICE_EXPIRY_MS = 30_000L
private val mac = Regex("[0-9A-F]{12}|[0-9A-F]{2}(:[0-9A-F]{2}){5}|[0-9A-F]{2}(-[0-9A-F]{2}){5}")

internal fun normalAddress(value: String): String? {
    val address = value.trim().uppercase()
    if (!mac.matches(address)) return null
    return address.replace(":", "").replace("-", "").chunked(2).joinToString(":")
}

internal fun nearbyDevices(preferred: String?, nearby: Collection<ScaleDevice>, nowElapsed: Long): List<ScaleDevice> {
    val selected = preferred?.let(::normalAddress)
    return nearby.mapNotNull { device ->
        if (nowElapsed - device.lastSeenElapsedMs !in 0..DEVICE_EXPIRY_MS) return@mapNotNull null
        normalAddress(device.address)?.let { device.copy(address = it) }
    }.sortedWith(compareByDescending<ScaleDevice> { it.address == selected }
        .thenByDescending { it.lastSeenElapsedMs }.thenByDescending { it.rssi }.thenBy { it.address })
        .distinctBy { it.address }
}

internal fun selectDevice(preferred: String?, nearby: Collection<ScaleDevice>, nowElapsed: Long): ScaleDevice? {
    val candidates = nearbyDevices(preferred, nearby, nowElapsed)
    if (preferred == null) return candidates.singleOrNull()
    return candidates.firstOrNull { it.address == normalAddress(preferred) }
}

internal class DeviceSession {
    private var generation = 0L
    var address: String? = null
        private set

    fun begin(value: String): Long? {
        if (address != null) return null
        address = normalAddress(value) ?: return null
        return ++generation
    }

    fun accepts(token: Long, value: String) = token == generation && address == value
    fun end() { address = null }
}

internal data class DeviceChoice(
    val preferred: String? = null,
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
)

internal fun freshAdvertisement(seen: Long, previous: Long?, now: Long): Boolean =
    now - seen in 0..DEVICE_EXPIRY_MS && (previous == null || seen >= previous)

internal fun acceptsBroadcast(
    preferred: String?, active: String?, nearby: Collection<ScaleDevice>, address: String, now: Long,
): Boolean {
    if (active != null && active != address) return false
    return selectDevice(preferred ?: active, nearby, now)?.address == address
}
