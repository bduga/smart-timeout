package com.ljug.power_central.domain

/**
 * Represents a single logged action taken by the app for auditing and transparency.
 */
data class ActionLogEntry(
    val id: String,
    val timestamp: Long,
    val action: String,
    val reason: String
)
