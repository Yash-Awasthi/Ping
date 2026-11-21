package com.ping.app

import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manifest is Ping's privacy statement, so it is checked where the platform reads it: the
 * installed app's own permission list. A unit test on the source manifest would not see what a
 * dependency's merged manifest adds.
 */
class ManifestTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun requested(): List<String> =
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            .orEmpty()
            .filter { it.startsWith("android.permission.") }
            .sorted()

    /**
     * Every permission Ping may ask for, and nothing else, with the `maxSdkVersion` it is declared
     * for. The platform drops a permission from [requested] once this device is past its
     * maxSdkVersion, so the expectation is filtered the same way. INTERNET is missing on purpose:
     * Ping talks over Bluetooth and Wi-Fi Direct, and a dependency that adds HTTP is exactly the
     * regression this pins (plan.md R7). A new entry here is a decision, not a side effect.
     */
    private val expected =
        mapOf(
            // Bluetooth: Nearby Connections uses BLE and Wi-Fi Direct. The two legacy permissions
            // only matter up to API 30.
            "android.permission.BLUETOOTH" to 30,
            "android.permission.BLUETOOTH_ADMIN" to 30,
            "android.permission.BLUETOOTH_ADVERTISE" to null,
            "android.permission.BLUETOOTH_CONNECT" to null,
            "android.permission.BLUETOOTH_SCAN" to null,
            // Wi-Fi Direct, and the state-only permissions Nearby reads.
            "android.permission.ACCESS_NETWORK_STATE" to null,
            "android.permission.ACCESS_WIFI_STATE" to null,
            "android.permission.CHANGE_NETWORK_STATE" to null,
            "android.permission.CHANGE_WIFI_STATE" to null,
            // Region: gates BLE/Wi-Fi scans before NEARBY_WIFI_DEVICES exists (API 33).
            "android.permission.ACCESS_COARSE_LOCATION" to 32,
            "android.permission.ACCESS_FINE_LOCATION" to 32,
            "android.permission.NEARBY_WIFI_DEVICES" to null,
            // Camera for the gesture, vibration for its feedback.
            "android.permission.CAMERA" to null,
            "android.permission.VIBRATE" to null,
            // The two foreground services and their notification.
            "android.permission.FOREGROUND_SERVICE" to null,
            "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE" to null,
            "android.permission.POST_NOTIFICATIONS" to null,
        ).filterValues { max -> max == null || Build.VERSION.SDK_INT <= max }
            .keys
            .sorted()

    @Test
    fun theInstalledAppDoesNotAskForInternet() {
        val asked = requested()
        assertFalse(
            "Ping is offline; android.permission.INTERNET is in the installed app.",
            asked.contains("android.permission.INTERNET"),
        )
    }

    @Test
    fun theAppAsksForExactlyThePermissionsTheScreensUse() {
        val asked = requested()
        assertTrue(
            "permissions changed: missing ${expected - asked.toSet()}, unexpected ${asked - expected.toSet()}",
            asked == expected,
        )
    }

    @Test
    fun noPermissionIsGrantedThatTheAppCannotUse() {
        // A permission the manifest no longer declares must not still be granted to this install
        // (a stale grant would hide a manifest regression on a developer's phone).
        val declared = requested().toSet()
        val granted =
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .filter { it.startsWith("android.permission.") }
                .filter { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        assertTrue("granted but not declared: ${granted - declared}", (granted - declared).isEmpty())
    }
}
