package com.ljug.power_central.domain

import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for persisting and observing recent actions taken by the app.
 */
interface ActionLogRepository {
    fun logAction(action: String, reason: String)
    fun getLogs(): List<ActionLogEntry>
    fun observeLogs(): Flow<List<ActionLogEntry>>
    fun clearLogs()
}
