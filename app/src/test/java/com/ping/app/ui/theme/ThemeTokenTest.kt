package com.ping.app.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tokens only hold if nothing bypasses them. The theme owns the ARGB literals; this test fails the
 * build the moment a screen inlines a colour again, and names the file and line that did it.
 */
class ThemeTokenTest {
    private fun kotlinSources(): List<File> {
        // Gradle runs unit tests with the module directory as the working directory.
        val root = File("src/main/java")
        assertTrue("source tree not found from ${File(".").absolutePath}", root.isDirectory)
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun `no raw colour literals outside the theme`() {
        val files = kotlinSources()
        assertTrue("the scan found ${files.size} files", files.size > 40)
        val offenders = mutableListOf<String>()
        files.forEach { file ->
            if (file.invariantSeparatorsPath.endsWith("/ui/theme/Theme.kt")) return@forEach
            file.readLines().forEachIndexed { index, line ->
                if (RAW_COLOR.containsMatchIn(line)) offenders += "${file.path}:${index + 1}"
            }
        }
        assertTrue(
            "raw colour literals belong in Theme.kt; use a PingColors token instead:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `the theme declares every token`() {
        val theme = File("src/main/java/com/ping/app/ui/theme/Theme.kt").readText()
        listOf("object PingSpacing", "object PingRadius", "object PingMotion", "object PingColors")
            .forEach { declaration ->
                assertTrue("Theme.kt is missing `$declaration`", theme.contains(declaration))
            }
        listOf("PingShapes", "PingTypography").forEach { declaration ->
            assertTrue("Theme.kt no longer ships $declaration", theme.contains(declaration))
        }
    }

    private companion object {
        val RAW_COLOR = Regex("""Color\(0x""")
    }
}
