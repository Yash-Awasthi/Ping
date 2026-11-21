package com.ping.app.ui.theme

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.R
import com.ping.app.ui.components.PingIconButton
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Target size, measured on the rendered node rather than on the modifier someone wrote.
 *
 * Two floors, because WCAG 2.2 has two: 24 dp is the AA floor (2.5.8) and 48 dp is what the app
 * actually promises for icon-only controls (2.5.5), where a finger aims without a label to help.
 * Material3's own [androidx.compose.material3.IconButton] is 40 dp, which is why Ping routes every
 * icon button through [PingIconButton]: the size is decided once and checked here.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TouchTargetTest {
    @get:Rule
    val compose = createComposeRule()

    private fun SemanticsNodeInteraction.assertMinSize(
        what: String,
        minDp: Float,
    ) {
        val bounds = getBoundsInRoot()
        val width = bounds.right.value - bounds.left.value
        val height = bounds.bottom.value - bounds.top.value
        assertTrue(
            "$what is $width x $height dp, needs ${minDp}dp square",
            width + 0.5f >= minDp && height + 0.5f >= minDp,
        )
    }

    @Test
    fun `PingIconButton meets the 48 dp floor`() {
        compose.setContent {
            PingTheme {
                PingIconButton(onClick = {}, modifier = Modifier.testTag("icon-button")) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                }
            }
        }
        compose.onNodeWithTag("icon-button").assertMinSize("Ping icon button", MinimumTouchTarget.value)
    }

    @Test
    fun `material buttons clear the WCAG 2_2 AA floor`() {
        // A TextButton is 40 dp by Material's spec. Ping does not override the height, so the honest
        // claim is the AA floor, not 48: a promise the widget does not keep is worse than a smaller
        // one it does.
        compose.setContent {
            PingTheme {
                TextButton(onClick = {}, modifier = Modifier.testTag("text-button")) { Text("OK") }
            }
        }
        compose.onNodeWithTag("text-button").assertMinSize("text button", 24f)
    }

    @Test
    fun `the check is a measurement, not a default`() {
        // A deliberately small control must fail the same assertion, otherwise the tests above would
        // pass on any control at all.
        compose.setContent {
            PingTheme {
                PingIconButton(onClick = {}, modifier = Modifier.size(32.dp).testTag("dense")) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                }
            }
        }
        val failure =
            runCatching {
                compose.onNodeWithTag("dense").assertMinSize("dense icon button", MinimumTouchTarget.value)
            }.exceptionOrNull()
        assertTrue("a 32 dp control must not pass a 48 dp check", failure != null)
    }

    @Test
    fun `an icon button carries a click action and a label`() {
        // Geometry is not the only affordance: a screen reader needs the action and a name.
        compose.setContent {
            PingTheme {
                PingIconButton(onClick = {}, modifier = Modifier.testTag("labelled")) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(R.string.shortcut_swap),
                    )
                }
            }
        }
        val node = compose.onNodeWithTag("labelled")
        assertTrue(
            "no click action on the control",
            node.fetchSemanticsNode().config.contains(SemanticsActions.OnClick),
        )
        val labels =
            node
                .fetchSemanticsNode()
                .config
                .getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }
                .orEmpty()
        assertTrue("no content description on the control", labels.isNotEmpty())
    }
}
