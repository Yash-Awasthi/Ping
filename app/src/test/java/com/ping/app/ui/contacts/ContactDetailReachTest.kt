package com.ping.app.ui.contacts

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.data.ContactRepository
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import com.ping.app.ui.screenshots.FakeContactDao
import com.ping.app.ui.theme.PingTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Delete is destructive, so it must not sit at the end of a scroll: a card with a long note would
 * put it past the fold on a phone. The screen pins it below the scrolling details; this test measures
 * that, including after a swipe, so re-nesting it fails here.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ContactDetailReachTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val longCard =
        Contact(
            id = "long",
            displayName = "Ada Lovelace",
            phone = "+91 90000 11111",
            email = "ada@example.com",
            note = "A note long enough to push every control below the fold. ".repeat(20),
            receivedAt = 1_763_900_000_000,
        )

    private fun show(card: Contact) {
        val viewModel = ContactDetailViewModel(ContactRepository(FakeContactDao(listOf(card))), card.id)
        // The screen renders from the view model's flow; let the read land before composing.
        runBlocking { withTimeout(5_000) { viewModel.state.first { it !is UiState.Loading } } }
        compose.setContent {
            PingTheme { ContactDetailScreen(contactId = card.id, onBack = {}, viewModel = viewModel) }
        }
    }

    @Test
    fun `delete is on screen before any scrolling, even with a long card`() {
        show(longCard)
        compose.onNodeWithTag("contact-delete").assertIsDisplayed()
    }

    @Test
    fun `delete stays put while the details scroll`() {
        show(longCard)
        val note = compose.onNodeWithText("A note long enough", substring = true)
        val noteBefore = note.getBoundsInRoot()
        val before = compose.onNodeWithTag("contact-delete").getBoundsInRoot()
        compose.onNodeWithTag("contact-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        val after = compose.onNodeWithTag("contact-delete").getBoundsInRoot()
        assertTrue(
            "the details did not scroll, so the pinning was never exercised",
            note.getBoundsInRoot().top < noteBefore.top,
        )
        assertEquals("delete moved with the scrolled content", before, after)
    }

    @Test
    fun `delete sits in the bottom band, inside one-hand reach`() {
        show(longCard)
        val bounds = compose.onNodeWithTag("contact-delete").getBoundsInRoot()
        val centre = ((bounds.top + bounds.bottom) / 2).value
        val reach = centre / ReachTestSupport.screenHeight(context)
        assertTrue("delete centre is at $reach of the screen height, not the bottom band", reach > 0.66f)
    }
}

/** Screen height in dp for the qualifiers this class runs under. */
internal object ReachTestSupport {
    fun screenHeight(context: Context): Float = context.resources.displayMetrics.run { heightPixels / density }
}
