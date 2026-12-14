package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `app name matches StrideMeter`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("StrideMeter", appName)
  }

  @Test
  fun `navigation tabs and home scope tabs render cleanly`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Today").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_app_tracking_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("scope_tab_overall").assertIsDisplayed()
    composeTestRule.onNodeWithTag("scope_tab_outdoor").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Outdoor Distance").assertIsDisplayed()
    composeTestRule.onNodeWithTag("scope_tab_indoor").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Indoor Distance").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_map").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("map_search_input").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_coach").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("coach_message_input").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_trends").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("trends_mode_daily_7").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_goals").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Daily Step Goal").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_setup").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Phone Setup").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_profile").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Profile & Privacy").assertIsDisplayed()
  }
}
