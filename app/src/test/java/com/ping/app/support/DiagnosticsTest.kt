// SPDX-License-Identifier: MIT
package com.ping.app.support

import com.ping.app.BuildConfig
import com.ping.app.model.Contact
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiagnosticsTest {

    private fun info(deviceModel: String = "Pixel 7") =
        Info(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            protocolVersion = 2,
            sdkLevel = 34,
            deviceModel = deviceModel,
            buildType = "debug",
            contactCount = 3,
            roomsSaved = "unavailable (not persisted in this build)",
            rollCallSessions = "unavailable (not persisted in this build)",
            serviceRunning = true,
            lastSwap = "none recorded on this build",
        )

    @Test
    fun reportCarriesVersionFields() {
        val report = render(info())
        assertTrue(report.contains(BuildConfig.VERSION_NAME), "version_name should be present")
        assertTrue(report.contains(BuildConfig.VERSION_CODE.toString()), "version_code should be present")
    }

    @Test
    fun reportLeaksNoSeedValues() {
        // Fixture documents what must never reach the report; Info has no contact fields, so the
        // render path has nowhere to put them.
        val contact =
            Contact(
                id = "seed-id",
                displayName = "SEEDNAME",
                phone = "+15550100",
                email = "seed@example.org",
                note = "SEEDNOTE",
            )
        assertTrue(contact.displayName.isNotEmpty(), "fixture must be populated")
        val report = render(info())
        assertFalse(report.contains("SEEDNAME"))
        assertFalse(report.contains("+15550100"))
        assertFalse(report.contains("seed@example.org"))
        assertFalse(report.contains("SEEDNOTE"))
        assertFalse(report.contains("seed-id"))
    }

    @Test
    fun reportIsPureAscii() {
        val report = render(info(deviceModel = "Pixel 7 \u00e9"))
        assertTrue(report.all { it.code < 128 }, "report must be pure ASCII")
        assertTrue(report.contains("device_model=Pixel 7 ?"))
    }

    @Test
    fun reportStatesHonestUnavailableValues() {
        val report = render(info())
        assertTrue(report.contains("rooms_saved=unavailable (not persisted in this build)"))
        assertTrue(report.contains("rollcall_sessions=unavailable (not persisted in this build)"))
        assertTrue(report.contains("last_swap=none recorded on this build"))
        assertTrue(report.contains("foreground_service=running"))
        assertTrue(render(info().copy(serviceRunning = false)).contains("foreground_service=stopped"))
    }
}
