package com.ljug.power_central

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import org.robolectric.Shadows.shadowOf

/** Grants or revokes "Modify system settings" for the app under test. */
fun setCanWriteSettings(context: Context, allowed: Boolean) {
    val appOps = context.getSystemService(AppOpsManager::class.java)
    shadowOf(appOps).setMode(
        AppOpsManager.OPSTR_WRITE_SETTINGS,
        Process.myUid(),
        context.packageName,
        if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED
    )
}
