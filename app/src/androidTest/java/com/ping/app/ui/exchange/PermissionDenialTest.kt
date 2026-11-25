package com.ping.app.ui.exchange

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ping.app.R
import com.ping.app.ui.MainActivity
import com.ping.app.ui.QuickLaunch
import com.ping.app.utils.RequiredPermissions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A denied permission must be explained and must not crash the app. The denial screen is one
 * screen for the whole set (see ExchangeScreen), so rendering it is proven once, while each
 * dangerous permission is checked against the system on its own.
 */
@RunWith(AndroidJUnit4::class)
class PermissionDenialTest {

    // Each test launches the activity with its own intent, so the rule only waits for idleness.
    @get:Rule val compose = createEmptyComposeRule()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Filled in by [fixDenials] and cleared by [unfixDenials]. */
    private val flagged = mutableListOf<String>()

    /**
     * A plain denial shows the system's ask dialog, which covers the screen the test wants to read.
     * USER_FIXED makes the ask return denied immediately, which is exactly the state the rationale
     * screen exists for. Revoking instead is not an option: it kills this test's own process.
     */
    @Before
    fun fixDenials() {
        for (permission in RequiredPermissions.all) {
            if (!denied(permission)) continue
            shell("pm set-permission-flags ${context.packageName} $permission user-fixed user-set")
            flagged += permission
        }
    }

    @After
    fun unfixDenials() {
        for (permission in flagged) {
            shell("pm clear-permission-flags ${context.packageName} $permission user-fixed user-set")
        }
        flagged.clear()
    }

    @Test
    fun requiredPermissionsAgreesWithTheSystemForEveryDangerousPermission() {
        for (permission in DANGEROUS) {
            assertEquals(
                "RequiredPermissions disagrees with the system about $permission",
                denied(permission),
                permission in RequiredPermissions.missing(context),
            )
        }
    }

    @Test
    fun aDeniedPermissionShowsTheRationaleAndDoesNotCrash() {
        // The screen is the same for any permission, and a fresh install has at least the camera
        // denied. A device where something already granted every permission (SmokeTest grants up
        // front, and a rerun starts from that state) cannot show a denial at all, so the check is
        // skipped rather than failed: the state, not the code, decides. Revoking is not an option,
        // because revoking a runtime permission kills this test's own process.
        val missing = RequiredPermissions.missing(context)
        Assume.assumeTrue(
            "this device already granted every permission, so there is no denial screen to read",
            missing.isNotEmpty(),
        )

        // Explicit component with the quick-launch extra: no action, so ActivityScenario can resolve it.
        val swap = Intent(context, MainActivity::class.java).putExtra(QuickLaunch.EXTRA_ROUTE, QuickLaunch.SWAP)
        ActivityScenario.launch<MainActivity>(swap).use {
            val title = context.getString(R.string.perm_rationale_title)
            // The first polls run before the activity has composed a root, and fetch throws instead of
            // returning empty in that window, so the retry has to absorb it.
            compose.waitUntil(45_000) {
                runCatching { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                    .getOrDefault(false)
            }
            compose.onNodeWithText(title).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.perm_rationale_subtitle)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.perm_rationale_open_settings)).assertIsDisplayed()

            // Still composed and still answering after a couple of seconds: no crash from the denial.
            Thread.sleep(2_000)
            compose.onNodeWithText(title).assertIsDisplayed()
        }
    }

    private fun denied(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED

    /** Runs a shell command to completion, so a slow `pm` has finished before the next step. */
    private fun shell(command: String) {
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
    }

    private companion object {
        /** Every manifest permission the user can refuse, at this API level. */
        val DANGEROUS =
            buildList {
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.POST_NOTIFICATIONS)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_SCAN)
                    add(Manifest.permission.BLUETOOTH_ADVERTISE)
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.NEARBY_WIFI_DEVICES)
                } else {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }
    }
}
