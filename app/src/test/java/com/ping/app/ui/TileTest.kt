package com.ping.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ping.app.ui.navigation.Exchange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The tile only helps if Settings can find it and the route it opens is the swap screen. Both
 * halves are pinned here, because either one alone can pass while the tile does nothing useful.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TileTest {
    private val manifest = File("src/main/AndroidManifest.xml")

    private fun services(): List<Element> {
        // Gradle runs unit tests with the module directory as the working directory.
        assertTrue("manifest not found from ${File(".").absolutePath}", manifest.isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val nodes = document.getElementsByTagName("service")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName == tag }

    /** The action of the first intent-filter, which is enough for these single-filter services. */
    private fun Element.action(): String? =
        children("intent-filter")
            .flatMap { it.children("action") }
            .firstOrNull()
            ?.getAttribute("android:name")

    @Test
    fun `settings can bind the tile and it carries a label`() {
        val tile = services().firstOrNull { it.action() == QS_TILE }
        assertNotNull("no service declares the $QS_TILE intent-filter", tile)
        tile!!
        assertEquals(".ui.SwapTileService", tile.getAttribute("android:name"))
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tile.getAttribute("android:permission"))
        assertEquals("true", tile.getAttribute("android:exported"))
        val label = tile.getAttribute("android:label")
        assertTrue("the tile label is not a resource: $label", label.startsWith("@string/"))
        val strings = File("src/main/res/values/strings.xml").readText()
        val name = label.removePrefix("@string/")
        assertTrue("$label is not declared in strings.xml", Regex("name=\"$name\"").containsMatchIn(strings))
    }

    @Test
    fun `the swap route is the Exchange screen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertSame(Exchange, QuickLaunch.keyOf(QuickLaunch.intent(context, QuickLaunch.SWAP)))
    }

    @Test
    fun `the tile opens the swap route`() {
        // The click handler cannot be driven without a real TileService, so the wiring it uses
        // is read instead; changing the route there without this line fails the build.
        val source = File("src/main/java/com/ping/app/ui/SwapTileService.kt").readText()
        assertTrue(
            "SwapTileService no longer builds its intent from QuickLaunch.SWAP",
            "QuickLaunch.intent(this, QuickLaunch.SWAP)" in source,
        )
    }

    private companion object {
        const val QS_TILE = "android.service.quicksettings.action.QS_TILE"
    }
}
