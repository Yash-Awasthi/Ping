package com.ping.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.ui.theme.LocalReducedMotion
import com.ping.app.ui.theme.PingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendered with motion off, so every state draws its still frame and the test cannot hang on the
 * loop: each one must exist and announce its own label to a screen reader.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ConnectionStatusRenderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `every state renders and announces its label with motion off`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PingTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        ConnectionState.entries.forEach { state ->
                            ConnectionStatusIndicator(state = state, modifier = Modifier.testTag(state.name), size = 32)
                        }
                    }
                }
            }
        }
        ConnectionState.entries.forEach { state ->
            compose.onNodeWithTag(state.name).assertExists()
            compose
                .onNodeWithContentDescription(context.getString(styleOf(state).label))
                .assertExists()
        }
    }
}
