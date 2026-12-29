package com.ljug.power_central.data

import android.content.Context
import android.content.SharedPreferences
import com.ljug.power_central.domain.ActionLogEntry
import com.ljug.power_central.domain.ActionLogRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * SharedPreferences-backed circular log storing up to [maxEntries] recent actions.
 */
class SharedPrefsActionLogRepository(
    context: Context,
    private val maxEntries: Int = MAX_ENTRIES
) : ActionLogRepository {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    override fun logAction(action: String, reason: String) {
        val currentLogs = getLogs().toMutableList()
        val entry = ActionLogEntry(
            id = UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            action = action,
            reason = reason
        )
        currentLogs.add(0, entry)
        val trimmed = if (currentLogs.size > maxEntries) {
            currentLogs.take(maxEntries)
        } else {
            currentLogs
        }
        saveLogs(trimmed)
    }

    @Synchronized
    override fun getLogs(): List<ActionLogEntry> {
        val rawJson = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return try {
            val jsonArray = JSONArray(rawJson)
            val list = mutableListOf<ActionLogEntry>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    ActionLogEntry(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        action = obj.optString("action", ""),
                        reason = obj.optString("reason", "")
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    override fun observeLogs(): Flow<List<ActionLogEntry>> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LOGS || key == null) {
                trySend(getLogs())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getLogs())
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    @Synchronized
    override fun clearLogs() {
        prefs.edit().remove(KEY_LOGS).apply()
    }

    private fun saveLogs(logs: List<ActionLogEntry>) {
        val jsonArray = JSONArray()
        for (entry in logs) {
            val obj = JSONObject().apply {
                put("id", entry.id)
                put("timestamp", entry.timestamp)
                put("action", entry.action)
                put("reason", entry.reason)
            }
            jsonArray.put(obj)
        }
        prefs.edit().putString(KEY_LOGS, jsonArray.toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "power_central_action_logs"
        const val KEY_LOGS = "action_logs_json"
        const val MAX_ENTRIES = 500
    }
}
