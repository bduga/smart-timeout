package com.ljug.power_central.ui

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ljug.power_central.ui.theme.SmartTimeoutTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScreenTimeoutViewModel by viewModels()

    // Without this the service still works, but its notification and Stand Down button are hidden
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SmartTimeoutTheme {
                val state by viewModel.uiState.collectAsState()
                ScreenTimeoutScreen(
                    state = state,
                    onToggleService = ::onToggleService,
                    onSetBatteryTimeout = viewModel::setBatteryTimeout,
                    onSetPowerSaveTimeout = viewModel::setPowerSaveTimeout,
                    onSetChargingTimeout = viewModel::setChargingTimeout,
                    onClearLogs = viewModel::clearLogs,
                    onDismissMessage = viewModel::dismissUserMessage
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Seamlessly refresh when user returns from Android Settings
        viewModel.refreshState()
        viewModel.ensureServiceRunning()
    }

    private fun onToggleService(enabled: Boolean) {
        viewModel.toggleService(enabled)
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Desktop Mode multi-window resizing: retain state without activity teardown
        viewModel.refreshState()
    }
}
