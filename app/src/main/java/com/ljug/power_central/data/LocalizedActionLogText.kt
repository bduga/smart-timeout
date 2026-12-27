package com.ljug.power_central.data

import android.content.Context
import com.ljug.power_central.R
import com.ljug.power_central.domain.ActionLogText
import com.ljug.power_central.domain.TimeoutOption

class LocalizedActionLogText(private val context: Context) : ActionLogText {
    override fun timeoutSet(timeoutMs: Int) = format(R.string.log_action_timeout_set, timeoutMs)
    override fun baselineCaptured(timeoutMs: Int) = format(R.string.log_action_baseline_captured, timeoutMs)
    override fun baselineRestored(timeoutMs: Int) = format(R.string.log_action_baseline_restored, timeoutMs)

    override val initialCaptureReason get() = context.getString(R.string.log_reason_initial_capture)
    override val externalChangeReason get() = context.getString(R.string.log_reason_external_change)
    override val standDownReason get() = context.getString(R.string.log_reason_service_stand_down)

    private fun format(resId: Int, timeoutMs: Int) =
        context.getString(resId, TimeoutOption.formatDuration(context, timeoutMs))
}
