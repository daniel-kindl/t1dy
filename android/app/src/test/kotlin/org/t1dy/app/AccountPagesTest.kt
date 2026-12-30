package org.t1dy.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.t1dy.app.ui.LoginPage
import org.t1dy.app.ui.SettingsPage
import org.t1dy.app.ui.T1DyTheme
import org.t1dy.core.GlucoseUnit

@RunWith(AndroidJUnit4::class)
class AccountPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun showLogin(
        busy: Boolean = false,
        error: LoginError? = null,
    ) = compose.setContent {
        T1DyTheme { LoginPage("", busy, error) { username, password -> calls += "$username/$password" } }
    }

    private fun showSettings() =
        compose.setContent {
            T1DyTheme {
                SettingsPage(
                    username = "anna",
                    unit = GlucoseUnit.MMOL_PER_LITER,
                    version = "0.1.0",
                    onUnit = { calls += it.name },
                    onLogOut = { calls += "log out" },
                    onBack = { calls += "back" },
                )
            }
        }

    @Test
    fun `the login needs both fields and hides the password`() {
        showLogin()
        compose.onNodeWithText("Log in").performClick()
        compose.onNodeWithContentDescription("Dexcom username").performTextInput("anna")
        compose.onNodeWithText("Log in").performClick()
        assertEquals(emptyList<String>(), calls)

        compose.onNodeWithContentDescription("Password").performTextInput("secret")
        // The screen reader and other tools see a field with this property as dots.
        val isPassword = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        compose.onNodeWithContentDescription("Password").assert(isPassword)
        compose.onNodeWithContentDescription("Dexcom username").assert(isPassword.not())
        compose.onNodeWithText("Log in").performClick()
        assertEquals(listOf("anna/secret"), calls)
        compose.onNodeWithText("Keep the G7 app and its alerts on.").assertIsDisplayed()
    }

    @Test
    fun `the login waits for one answer at a time`() {
        showLogin(busy = true)
        compose.onNodeWithText("Logging in").assertIsNotEnabled()
    }

    @Test
    fun `a wrong login is named`() {
        showLogin(error = LoginError.WRONG_LOGIN)
        compose.onNodeWithText("Wrong username or password").assertIsDisplayed()
    }

    @Test
    fun `the unit can change`() {
        showSettings()
        compose.onNodeWithText("mmol/L").assertIsSelected()
        compose.onNodeWithText("mg/dL").performClick()
        assertEquals(listOf("MG_PER_DECILITER"), calls)
    }

    @Test
    fun `a logout needs a second step`() {
        showSettings()
        compose.onNodeWithText("Log out").performClick()
        compose.onNodeWithText("Log out of Dexcom Share?").assertIsDisplayed()
        assertEquals(emptyList<String>(), calls)
        compose.onAllNodesWithText("Log out").onLast().performClick()
        assertEquals(listOf("log out"), calls)
    }
}
