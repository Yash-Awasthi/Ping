package com.ping.app

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ping.app.ui.MainActivity
import com.ping.app.utils.RequiredPermissions
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The cheapest thing that can only fail on a real Android version: start the app and read the home
 * screen. It catches a missing permission, an unresolvable Hilt graph, a native library that is not
 * there for this ABI, and a minSdk accident — none of which the JVM tests can see. Kept to one test
 * and no navigation so `scripts/matrix.sh` can afford to run it on every API level it supports.
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {

    @get:Rule val compose = createEmptyComposeRule()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * Granted up front: the permission ask is a system dialog, and a smoke test that has to dismiss it
     * is measuring the dialog rather than the app.
     *
     * Reading the command's output to EOF is what waits for it. The shell writes its result there,
     * and returning early lets the launch below race the grant — on a slow image the app then asks
     * for a permission the test thought it had already given, and the dialog hides the home screen.
     */
    @Before
    fun grantEverything() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        RequiredPermissions.all.forEach { permission ->
            val grant = automation.executeShellCommand("pm grant ${context.packageName} $permission")
            ParcelFileDescriptor.AutoCloseInputStream(grant).use { it.readBytes() }
        }
    }

    @Test
    fun theAppStartsAndShowsItsHomeScreen() {
        val tagline = context.getString(R.string.home_tagline)

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            // The first frames have no Compose hierarchy at all, so the predicate has to tolerate that.
            compose.waitUntil(timeoutMillis = 30_000) {
                runCatching {
                    compose
                        .onAllNodesWithText(tagline)
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }.getOrDefault(false)
            }
            // Still on the home screen after the first frame: a crash would have taken the activity down.
            scenario.onActivity { activity -> check(!activity.isFinishing) { "home screen closed itself" } }
        }
    }
}
