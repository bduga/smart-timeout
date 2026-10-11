package com.ljug.power_central.data

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import com.ljug.power_central.domain.SystemSettingsAdapter

class AndroidSystemSettingsAdapter(
    private val context: Context
) : SystemSettingsAdapter {

    private val contentResolver = context.contentResolver
    private val powerManager by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    override fun canWriteSettings(): Boolean {
        return Settings.System.canWrite(context)
    }

    override fun getScreenOffTimeout(): Int {
        return try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000)
        } catch (e: Exception) {
            60_000
        }
    }

    override fun setScreenOffTimeout(timeoutMs: Int): Boolean {
        if (!canWriteSettings()) return false
        return try {
            Settings.System.putInt(
                contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                timeoutMs
            )
        } catch (e: Exception) {
            false
        }
    }

    override fun getStayOnWhilePluggedInFlags(): Int {
        return try {
            Settings.Global.getInt(contentResolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0)
        } catch (e: Exception) {
            0
        }
    }

    override fun isPowerSaveMode(): Boolean {
        return powerManager?.isPowerSaveMode == true
    }
}
