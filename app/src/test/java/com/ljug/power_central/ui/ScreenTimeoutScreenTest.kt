package com.ljug.power_central.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class ScreenTimeoutScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun permissionCard_displayedWhenPermissionMissing() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = false,
            currentSystemTimeoutMs = 60_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Permission Required").assertIsDisplayed()
        composeTestRule.onNodeWithText("Grant System Write Permission").assertIsDisplayed()
    }

    @Test
    fun profileChips_disabledWhenPermissionMissing() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = false,
            currentSystemTimeoutMs = 60_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        // Profile options are visible but uneditable (disabled)
        composeTestRule.onNodeWithText("15 seconds").assertIsNotEnabled()
        composeTestRule.onNodeWithText("1 hour").assertIsNotEnabled()
    }

    @Test
    fun permissionCard_hiddenWhenPermissionGranted() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            currentSystemTimeoutMs = 60_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Permission Required").assertDoesNotExist()
    }

    @Test
    fun profilesAndPresets_displayCorrectly() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            isServiceRunning = true,
            currentSystemTimeoutMs = 600_000,
            batteryTimeoutMs = 60_000,
            chargingTimeoutMs = 600_000,
            isCharging = true,
            pluggedSourceDescription = "Plugged In (AC)"
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        // Header branding
        composeTestRule.onNodeWithText("Power Central").assertIsDisplayed()

        // Battery and Charging cards
        composeTestRule.onNodeWithText("Battery Profile").assertExists()
        composeTestRule.onNodeWithText("Charging Profile").assertExists()

        // Power state and active timeout
        composeTestRule.onNodeWithText("Plugged In (AC)").assertExists()
        composeTestRule.onNodeWithText("10m").assertExists()
    }

    @Test
    fun failSafesCard_displayedWhenStayAwakeOrPowerSaveActive() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            isStayAwakeConflict = true,
            isPowerSaveMode = true
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("OS Policy Notices (No Step-on-Toes)").assertExists()
        composeTestRule.onAllNodesWithText("Developer Option 'Stay Awake' is active for this charging source. The screen will stay on indefinitely while plugged in regardless of timeout.")
            .onFirst()
            .assertExists()
        composeTestRule.onAllNodesWithText("Battery Saver is ON. The system power manager enforces an aggressive display timeout that supersedes custom profiles.")
            .onFirst()
            .assertExists()
    }

    @Test
    fun revertDefaultsButton_invokesCallback() {
        var revertClicked = false
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            hasCachedInitialTimeout = true,
            initialCachedTimeoutMs = 30_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = { revertClicked = true },
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Revert to System Baseline Defaults")
            .performScrollTo()
            .performClick()
        assertTrue(revertClicked)
    }

    @Test
    fun debugBuild_displays5SecondChits() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            currentSystemTimeoutMs = 60_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        // 5-second chips exist for both battery and charging profiles in debug builds
        val fiveSecNodes = composeTestRule.onAllNodesWithText("5 seconds")
        fiveSecNodes.assertCountEquals(2)
    }

    @Test
    fun footerNotice_isDisplayed() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            currentSystemTimeoutMs = 60_000
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onRevertToDefaults = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Longer screen timeout will use more battery.")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
