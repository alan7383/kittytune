package com.alananasss.kittytune.ui.profile

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class EditProfileSheetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun sampleUser() = User(
        id = 12345L,
        username = "Alan",
        avatarUrl = null,
        city = "Lyon",
        countryCode = "FR",
        description = "Electronic music enthusiast",
        permalink = "alan",
    )

    @Test
    fun editProfileSupportsCountryPickerValidationDiscardAndSave() {
        var savedPayload: EditProfileSavePayload? = null
        var dismissed = false

        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                MaterialTheme {
                    EditProfileScreenContent(
                        user = sampleUser(),
                        isSaving = false,
                        onBackClick = { dismissed = true },
                        onSave = { savedPayload = it },
                    )
                }
            }
        }

        // Save starts disabled when unchanged
        composeRule.onNodeWithTag("edit_profile_save").assertIsDisplayed().assertIsNotEnabled()

        // Clearing username shows validation error and keeps Save disabled
        composeRule.onNodeWithTag("edit_profile_name_field").performScrollTo().performTextClearance()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.profile_error_empty_name)).assertIsDisplayed()
        composeRule.onNodeWithTag("edit_profile_save").assertIsNotEnabled()

        // Entering valid username + city enables Save
        composeRule.onNodeWithTag("edit_profile_name_field").performTextInput("Alan Beats")
        composeRule.onNodeWithTag("edit_profile_city_field").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("edit_profile_city_field").performTextInput("Tokyo")

        // Open official 249-country picker, search for JP, select Japan
        composeRule.onNodeWithTag("edit_profile_country_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("country_picker_search").assertIsDisplayed().performTextInput("JP")
        composeRule.onNodeWithTag("country_option_JP").assertIsDisplayed().performClick()

        // Closing with unsaved changes prompts discard confirmation
        composeRule.onNodeWithTag("edit_profile_close").performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.profile_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.profile_discard_keep)).performClick()
        composeRule.waitForIdle()

        // Save emits the exact staged payload including ISO country_code
        composeRule.onNodeWithTag("edit_profile_save").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val payload = savedPayload
        assertNotNull(payload)
        assertEquals("Alan Beats", payload!!.username)
        assertEquals("Tokyo", payload.city)
        assertEquals("JP", payload.countryCode)
        assertEquals("Electronic music enthusiast", payload.bio)
        assertTrue(!dismissed)
    }
}
