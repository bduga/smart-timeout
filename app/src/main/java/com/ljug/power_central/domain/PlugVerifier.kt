package com.ljug.power_central.domain

/**
 * Catches a power connection that is not real. After being unplugged while asleep, the Googlebook
 * can keep reporting USB power until it is next plugged in, even in its own status bar, while
 * also reporting that the battery is discharging.
 *
 * Those two also appear together for a few seconds after a genuine plug-in, so the battery must
 * drain without interruption for [CONFIRM_MS] first.
 *
 * @param uptimeMs a clock that stops during sleep, so time asleep does not count as confirmation
 */
class PlugVerifier(private val uptimeMs: () -> Long) {

    private var drainingSince: Long? = null

    var isFalselyPlugged = false
        private set

    /** Draining, but not for long enough yet: [verify] should be called again. */
    val isWaiting: Boolean get() = drainingSince != null && !isFalselyPlugged

    /** Returns [claimed], or "on battery" if the claimed power connection has proved false. */
    fun verify(claimed: BatteryInfo): BatteryInfo {
        if (!claimed.isCharging || !claimed.isDischarging) {
            drainingSince = null
            isFalselyPlugged = false
            return claimed.copy(isDischarging = false)
        }
        val since = drainingSince ?: uptimeMs().also { drainingSince = it }
        isFalselyPlugged = uptimeMs() - since >= CONFIRM_MS
        return if (isFalselyPlugged) ON_BATTERY else claimed.copy(isDischarging = false)
    }

    companion object {
        const val CONFIRM_MS = 30_000L
        val ON_BATTERY = BatteryInfo(isCharging = false, pluggedType = 0)
    }
}
