package com.ljug.power_central.domain

/** Wording for the entries [ScreenTimeoutManager] logs. Defaults to English; the app supplies localized text. */
interface ActionLogText {
    fun timeoutSet(timeoutMs: Int): String =
        "Timeout set to ${TimeoutOption.formatDuration(timeoutMs)}"

    fun baselineCaptured(timeoutMs: Int): String =
        "Captured baseline timeout (${TimeoutOption.formatDuration(timeoutMs)})"

    fun baselineRestored(timeoutMs: Int): String =
        "Restored baseline timeout (${TimeoutOption.formatDuration(timeoutMs)})"

    val initialCaptureReason: String get() = "Initial baseline capture"
    val externalChangeReason: String get() = "Timeout changed outside the app"
    val standDownReason: String get() = "Dynamic management stood down"

    object Default : ActionLogText
}
