package com.ping.app.ui.screenshots

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.ping.app.auth.GestureCamera
import com.ping.app.model.Contact
import com.ping.app.model.Profile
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
import com.ping.app.ui.theme.PingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot baselines for Ping's screens, rendered on the JVM by Robolectric and written by
 * Roborazzi. A layout regression shows up as a failed `verifyRoborazziDebug`, with no device and no
 * emulator in the loop.
 *
 * Record after an intended change: dispatch the `screenshots` workflow, which runs
 * `recordRoborazziPlayDebug` on the same image that verifies the result, then commit the PNGs it
 * leaves under `app/src/test/screenshots/`. Recording on another OS does not match: Robolectric's
 * native graphics rasterise text with the host font stack.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {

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
            Contact(
                id = "3",
                displayName = "Адитя Шарма",
                email = "aditya@пример.рф",
                receivedAt = 1_763_700_000_000,
            ),
        )

    private val profile =
        Profile(
            displayName = "Yash Awasthi",
            phone = "+91 91111 22222",
            email = "yash@example.com",
            social = "@yash",
        )

    // Every view model is built here, outside the composition: lint's
    // ViewModelConstructorInComposable is right that a screen must not create its own.
    @Test
    fun home() {
        val (profiles, contacts) = repositories(profile, contacts)
        val viewModel = HomeViewModel(profiles, contacts)
        compose.setContent {
            PingTheme {
                HomeScreen(
                    onShareClick = {},
                    onRoomClick = {},
                    onPracticeClick = {},
                    onRollCallClick = {},
                    viewModel = viewModel,
                )
            }
        }
        compose.onRoot().captureRoboImage()
    }

    @Test
    fun contacts() {
        val (_, contactRepository) = repositories(profile, contacts)
        val viewModel = ContactsViewModel(contactRepository, context)
        compose.setContent {
            PingTheme { ContactsScreen(onContactClick = {}, viewModel = viewModel) }
        }
        compose.onRoot().captureRoboImage()
    }

    @Test
    fun profile() {
        val (profiles, contactRepository) = repositories(profile, contacts)
        val viewModel = ProfileViewModel(profiles, contactRepository, context)
        compose.setContent {
            PingTheme { ProfileScreen(viewModel = viewModel) }
        }
        compose.onRoot().captureRoboImage()
    }

    /** The first state of a swap: the camera permission is not granted, so nothing has started. */
    @Test
    fun exchange() {
        val (_, contactRepository) = repositories(profile, contacts)
        val viewModel = ExchangeViewModel(GestureCamera(context), contactRepository)
        compose.setContent {
            PingTheme { ExchangeScreen(onDone = {}, onBack = {}, viewModel = viewModel) }
        }
        compose.onRoot().captureRoboImage()
    }

    @Test
    fun practice() {
        val viewModel = PracticeViewModel(context, GestureCamera(context))
        compose.setContent {
            PingTheme { PracticeScreen(onBack = {}, viewModel = viewModel) }
        }
        compose.onRoot().captureRoboImage()
    }
}
