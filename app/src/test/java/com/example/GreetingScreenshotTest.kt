package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.components.StatusBadge
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.EmeraldGreenContainer
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GreetingScreenshotTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun statusBadge_displaysArabicWorkStatus() {
    composeTestRule.setContent {
      MyApplicationTheme {
        StatusBadge(
            text = "أنت في موقع العمل",
            color = EmeraldGreen,
            containerColor = EmeraldGreenContainer
        )
      }
    }

    composeTestRule.onNodeWithText("أنت في موقع العمل").assertIsDisplayed()
  }
}
