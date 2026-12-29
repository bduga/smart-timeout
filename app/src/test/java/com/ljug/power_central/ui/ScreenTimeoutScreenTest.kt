package com.ljug.power_central.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ljug.power_central.domain.ActionLogEntry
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
                onDismissMessage = {}
            )
        }

        // Profile options are visible but uneditable (disabled)
        composeTestRule.onAllNodesWithText("15 seconds").onFirst().assertIsNotEnabled()
        composeTestRule.onAllNodesWithText("1 hour").onFirst().assertIsNotEnabled()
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
            powerSaveTimeoutMs = 15_000,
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
                onDismissMessage = {}
            )
        }

        // Header branding
        composeTestRule.onNodeWithText("SmartTimeout").assertIsDisplayed()

        // Profile cards
        composeTestRule.onNodeWithText("Battery Profile").assertExists()
        composeTestRule.onNodeWithText("Power Saver Profile").assertExists()
        composeTestRule.onNodeWithText("Charging Profile").assertExists()

        // Power state and active timeout
        composeTestRule.onNodeWithText("Plugged In (AC)").assertExists()
        composeTestRule.onNodeWithText("10m").assertExists()
    }

    @Test
    fun failSafesCard_displayedWhenStayAwakeConflict() {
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
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("OS Policy Notices (No Step-on-Toes)").assertExists()
        composeTestRule.onAllNodesWithText("Developer Option 'Stay Awake' is active for this charging source. The screen will stay on indefinitely while plugged in regardless of timeout.")
            .onFirst()
            .assertExists()
        // Obsolete warning must no longer exist
        composeTestRule.onNodeWithText("Battery Saver is ON. The system power manager enforces an aggressive display timeout that supersedes custom profiles.")
            .assertDoesNotExist()
    }

    @Test
    fun cachedBaselineTimeout_displayedInHeroCard() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            hasCachedInitialTimeout = true,
            initialCachedTimeoutMs = 1_800_000 // 30m
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Cached system baseline timeout: 30m")
            .assertIsDisplayed()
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
                onDismissMessage = {}
            )
        }

        // 5-second chips exist for battery, power saver, and charging profiles in debug builds
        val fiveSecNodes = composeTestRule.onAllNodesWithText("5 seconds")
        fiveSecNodes.assertCountEquals(3)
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
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Longer screen timeout will use more battery.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun activityLog_emptyPopoverDisplaysFriendlyState() {
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            actionLogs = emptyList()
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onDismissMessage = {}
            )
        }

        // Click activity log button in TopAppBar
        composeTestRule.onNodeWithTag("action_log_button").performClick()

        // Check dialog title and empty state message
        composeTestRule.onNodeWithText("Activity Log").assertIsDisplayed()
        composeTestRule.onNodeWithText("No activity recorded yet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun activityLog_displaysActionsAndInvokesClear() {
        var clearCalled = false
        val state = ScreenTimeoutUiState(
            canWriteSettings = true,
            actionLogs = listOf(
                ActionLogEntry(
                    id = "1",
                    timestamp = 1700000000000L,
                    action = "Timeout set to 10m",
                    reason = "Power connected (AC)"
                ),
                ActionLogEntry(
                    id = "2",
                    timestamp = 1699999000000L,
                    action = "Restored baseline timeout (30s)",
                    reason = "Dynamic management stood down"
                )
            )
        )

        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = state,
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onClearLogs = { clearCalled = true },
                onDismissMessage = {}
            )
        }

        // Open popover
        composeTestRule.onNodeWithTag("action_log_button").performClick()

        // Verify title & count
        composeTestRule.onNodeWithText("Activity Log").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 recent actions").assertIsDisplayed()

        // Verify actions & reasons
        composeTestRule.onNodeWithText("Timeout set to 10m").assertIsDisplayed()
        composeTestRule.onNodeWithText("Reason: Power connected (AC)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Restored baseline timeout (30s)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Reason: Dynamic management stood down").assertIsDisplayed()

        // Verify Clear Log button
        composeTestRule.onNodeWithText("Clear Log").assertIsDisplayed().performClick()
        assertTrue(clearCalled)
    }

    @Test
    fun switch_canBeTurnedOffWithoutPermissionAndShowsPaused() {
        var toggledTo: Boolean? = null
        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = ScreenTimeoutUiState(canWriteSettings = false, isServiceRunning = true),
                onToggleService = { toggledTo = it },
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onDismissMessage = {}
            )
        }

        composeTestRule.onNodeWithText("Paused • Permission needed").assertExists()
        composeTestRule.onNodeWithTag("management_switch").performScrollTo().performClick()
        assertTrue(toggledTo == false)
    }

    @Test
    fun activityLog_copyPutsEntriesOnClipboard() {
        composeTestRule.setContent {
            ScreenTimeoutScreen(
                state = ScreenTimeoutUiState(
                    canWriteSettings = true,
                    actionLogs = listOf(ActionLogEntry("1", 1700000000000L, "Timeout set to 10m", "Power connected"))
                ),
                onToggleService = {},
                onSetBatteryTimeout = {},
                onSetChargingTimeout = {},
                onDismissMessage = {}
            )
        }
        composeTestRule.onNodeWithTag("action_log_button").performClick()

        composeTestRule.onNodeWithText("Copy").performClick()

        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val copied = app.getSystemService(android.content.ClipboardManager::class.java)
            .primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copied, copied.contains("Timeout set to 10m | Power connected"))
    }
}
