package com.ping.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.ui.components.EmptyState
import com.ping.app.ui.components.ErrorState
import com.ping.app.ui.components.LoadingState
import com.ping.app.ui.components.PermissionDeniedState
import com.ping.app.ui.theme.PingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Each shared state renders its own words, its tag, and (where offered) its actions. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenStatesTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `loading shows a spinner with the spoken label`() {
        compose.setContent { PingTheme { LoadingState(label = "Loading contacts") } }

        compose.onNodeWithTag("state-loading").assertExists()
        compose.onNodeWithContentDescription("Loading contacts").assertExists()
    }

    @Test
    fun `empty shows its title, body and action`() {
        var action = 0
        compose.setContent {
            PingTheme {
                EmptyState(
                    title = "No contacts yet",
                    body = "Swap with someone to add one.",
                    actionLabel = "Back",
                    onAction = { action++ },
                )
            }
        }

        compose.onNodeWithTag("state-empty").assertExists()
        compose.onNodeWithText("No contacts yet").assertExists()
        compose.onNodeWithText("Swap with someone to add one.").assertExists()
        compose.onNodeWithText("Back").performClick()
        assertEquals(1, action)
    }

    @Test
    fun `error shows its message and invokes retry`() {
        var retried = 0
        compose.setContent {
            PingTheme {
                ErrorState(
                    message = "Could not read your contacts.",
                    retryLabel = "Retry",
                    onRetry = { retried++ },
                )
            }
        }

        compose.onNodeWithTag("state-error").assertExists()
        compose.onNodeWithText("Could not read your contacts.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun `permission denied has both ways out`() {
        var settings = 0
        var notNow = 0
        compose.setContent {
            PingTheme {
                PermissionDeniedState(
                    title = "Permissions are off",
                    body = "Ping needs the camera to see the gesture.",
                    onOpenSettings = { settings++ },
                    onNotNow = { notNow++ },
                )
            }
        }

        compose.onNodeWithTag("state-permission").assertExists()
        compose.onNodeWithText("Permissions are off").assertExists()
        compose.onNodeWithText("Open Settings").performClick()
        compose.onNodeWithText("Not now").performClick()
        assertTrue("settings action was not wired", settings == 1)
        assertTrue("not-now action was not wired", notNow == 1)
    }
}
