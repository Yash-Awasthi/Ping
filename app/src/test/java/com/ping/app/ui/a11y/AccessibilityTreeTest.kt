package com.ping.app.ui.a11y

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.auth.GestureCamera
import com.ping.app.model.Contact
import com.ping.app.model.Profile
import com.ping.app.ui.components.LoadingState
import com.ping.app.ui.contacts.ContactsScreen
import com.ping.app.ui.contacts.ContactsViewModel
import com.ping.app.ui.exchange.ExchangeScreen
import com.ping.app.ui.exchange.ExchangeViewModel
import com.ping.app.ui.home.HomeScreen
import com.ping.app.ui.home.HomeViewModel
import com.ping.app.ui.practice.PracticeScreen
import com.ping.app.ui.practice.PracticeViewModel
import com.ping.app.ui.profile.ProfileScreen
import com.ping.app.ui.profile.ProfileViewModel
import com.ping.app.ui.screenshots.repositories
import com.ping.app.ui.theme.PingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A TalkBack pass that a build can repeat: each screen is rendered with real view models and its
 * semantics tree is checked, not its source. Three things are asserted, because those are what a
 * screen reader user notices first: every control has a name, every progress node carries a name of
 * its own, and the traversal order is the order the eye reads.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AccessibilityTreeTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val contacts =
        listOf(
            Contact(
                id = "1",
                displayName = "Aditya Sharma",
                phone = "+91 98765 43210",
                email = "aditya@example.com",
                receivedAt = 1_763_900_000_000,
            ),
            Contact(
                id = "2",
                displayName = "Meera Iyer",
                phone = "+91 90000 00002",
                receivedAt = 1_763_800_000_000,
                isFavorite = true,
            ),
        )

    private val profile =
        Profile(
            displayName = "Yash Awasthi",
            phone = "+91 91111 22222",
            email = "yash@example.com",
            social = "@yash",
        )

    /** The name TalkBack would say for a node: its content description, else its text. */
    private fun spokenName(node: SemanticsNode): String {
        val description =
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .joinToString(" ")
        if (description.isNotBlank()) return description
        return textOf(node)
    }

    private fun textOf(node: SemanticsNode): String =
        node.config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .joinToString(" ") { it.text }

    private fun controls(): List<SemanticsNode> = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()

    private fun unnamedControls(): List<SemanticsNode> = controls().filter { spokenName(it).isBlank() }

    private fun render(content: @Composable () -> Unit) {
        compose.setContent { PingTheme { content() } }
    }

    private fun audit(name: String) {
        val controls = controls()
        assertTrue("$name renders no controls at all, so this pass proved nothing", controls.size >= 3)

        val unnamed = unnamedControls()
        assertTrue(
            "$name has ${unnamed.size} control(s) a screen reader cannot name: " +
                unnamed.joinToString { it.boundsInRoot.toString() },
            unnamed.isEmpty(),
        )

        // An icon-only control has no text to size itself against, so it gets the 48 dp floor;
        // every other control only has to clear the 24 dp AA floor. A control below the fold of a
        // scrolling screen reports empty bounds: it is composed and named, but clipped, so there is
        // no size to judge until the user scrolls to it.
        val visible = controls.filter { !it.boundsInRoot.isEmpty }
        assertTrue("$name has nothing on screen to measure", visible.isNotEmpty())
        visible.forEach { node ->
            val bound = node.boundsInRoot
            val width = bound.right - bound.left
            val height = bound.bottom - bound.top
            val iconOnly = textOf(node).isBlank() && spokenName(node).isNotBlank()
            val floor = if (iconOnly) 48f else 24f
            assertTrue(
                "$name: ${spokenName(node)} is ${width}x$height dp, needs ${floor}dp square",
                width + 0.5f >= floor && height + 0.5f >= floor,
            )
        }

        // Traversal order is the semantics order; the eye reads top to bottom, then left to right.
        // Centre-y, not top: a 48 dp icon button beside a 40 dp text button sits 4 dp higher, which
        // is alignment, not reading order. Only placed controls take part: an unplaced one has no
        // position to sort by.
        val visual = visible.sortedWith(compareBy({ it.boundsInRoot.center.y }, { it.boundsInRoot.left }))
        assertEquals(
            "$name is announced out of reading order: " +
                "${visual.map { spokenName(it) }} vs ${visible.map { spokenName(it) }}",
            visual.map { spokenName(it) },
            visible.map { spokenName(it) },
        )

        val progress =
            compose
                .onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
        progress.forEach { node ->
            assertTrue(
                "a progress node at ${node.boundsInRoot} has no name of its own",
                spokenName(node).isNotBlank(),
            )
        }
    }

    @Test
    fun theAuditIsReal() {
        // A bare clickable shape must be caught, otherwise the named check above is a no-op.
        render {
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(onClick = {}),
            )
        }
        assertEquals("an unnamed control must be caught", 1, unnamedControls().size)
    }

    @Test
    fun home() {
        val (profiles, contactRepository) = repositories(profile, contacts)
        val viewModel = HomeViewModel(profiles, contactRepository)
        render {
            HomeScreen(
                onShareClick = {},
                onRoomClick = {},
                onPracticeClick = {},
                onRollCallClick = {},
                viewModel = viewModel,
            )
        }
        audit("home")
    }

    @Test
    fun contacts() {
        val (_, contactRepository) = repositories(profile, contacts)
        val viewModel = ContactsViewModel(contactRepository, context)
        render { ContactsScreen(onContactClick = {}, viewModel = viewModel) }
        audit("contacts")
    }

    @Test
    fun profile() {
        val (profiles, contactRepository) = repositories(profile, contacts)
        val viewModel = ProfileViewModel(profiles, contactRepository, context)
        render { ProfileScreen(viewModel = viewModel) }
        audit("profile")
    }

    @Test
    fun exchange() {
        val (_, contactRepository) = repositories(profile, contacts)
        val viewModel = ExchangeViewModel(GestureCamera(context), contactRepository)
        render { ExchangeScreen(onDone = {}, onBack = {}, viewModel = viewModel) }
        audit("exchange")
    }

    @Test
    fun practice() {
        val viewModel = PracticeViewModel(context, GestureCamera(context))
        render { PracticeScreen(onBack = {}, viewModel = viewModel) }
        audit("practice")
    }

    @Test
    fun theSharedSpinnerIsNamed() {
        // The screens' own progress is measured by audit(); this proves the shared one ships a name,
        // so the progress rule has something to hold on to even on a screen with nothing loading.
        render { LoadingState(label = "Loading contacts") }
        val progress =
            compose
                .onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
        assertEquals("the shared spinner must expose progress semantics", 1, progress.size)
        assertEquals("Loading contacts", spokenName(progress.first()))
    }
}
