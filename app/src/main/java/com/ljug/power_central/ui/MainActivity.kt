package com.ljug.power_central.ui

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ljug.power_central.ui.theme.PowerCentralTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScreenTimeoutViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            PowerCentralTheme {
                val state by viewModel.uiState.collectAsState()
                ScreenTimeoutScreen(
                    state = state,
                    onToggleService = viewModel::toggleService,
                    onSetBatteryTimeout = viewModel::setBatteryTimeout,
                    onSetPowerSaveTimeout = viewModel::setPowerSaveTimeout,
                    onSetChargingTimeout = viewModel::setChargingTimeout,
                    onRevertToDefaults = viewModel::revertToSystemDefaults,
                    onDismissMessage = viewModel::dismissUserMessage
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Seamlessly refresh when user returns from Android Settings
        viewModel.refreshState()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Desktop Mode multi-window resizing: retain state without activity teardown
        viewModel.refreshState()
    }
}
