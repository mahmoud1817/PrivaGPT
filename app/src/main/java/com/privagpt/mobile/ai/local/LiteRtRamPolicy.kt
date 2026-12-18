package com.privagpt.mobile.ai.local

import com.privagpt.mobile.core.hardware.DeviceTier

/** A conservative pressure check, not a guarantee about driver/native peak RAM. */
internal fun liteRtRamHeadroom(
    modelBytes: Long,
    availableMiB: Long,
    tier: DeviceTier,
    lowMemory: Boolean
): Boolean {
    if (modelBytes <= 0 || availableMiB <= 0 || lowMemory) return false
    val bytesPerMiB = 1L shl 20
    val modelMiB = (modelBytes - 1) / bytesPerMiB + 1
    val reserve = when (tier) {
        DeviceTier.ENTRY -> 640L
        DeviceTier.MID -> 768L
        DeviceTier.FLAGSHIP -> 1024L
    }
    return availableMiB > reserve && modelMiB <= (availableMiB - reserve) / 2
}
