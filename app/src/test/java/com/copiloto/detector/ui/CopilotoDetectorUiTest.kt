package com.copiloto.detector.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CopilotoDetectorUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `experimental bench displays real service controls, raw tree cards, parser card, logs, and navigates to settings`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("COPILOTO DETECTOR").assertIsDisplayed()
        composeTestRule.onNodeWithTag("service_status_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_accessibility_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("last_event_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("tree_read_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("parser_result_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("diagnostics_telemetry_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("copy_logs_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copiedText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copiedText.contains("COPILOTO DETECTOR — LOG EXPERIMENTAL"))

        // Navigate to Settings tab
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("AJUSTES DA BANCADA").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_open_accessibility_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("target_package_input").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("verbose_diagnostics_switch").performScrollTo().assertIsDisplayed()
    }
}
