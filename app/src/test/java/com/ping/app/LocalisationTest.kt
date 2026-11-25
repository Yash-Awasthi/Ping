package com.ping.app

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Localisation governance, as a check rather than a policy: user-facing text comes from resources,
 * every resource the source code asks for exists in the default language, and no translated file
 * invents a key the default language does not have (a key with no default is a crash waiting for the
 * one locale that has it).
 *
 * Exceptions are deliberate: emoji in the gesture naming table are symbols, not words, and that file
 * is outside the screen directories checked below.
 */
class LocalisationTest {
    private val main = File("src/main/java")
    private val res = File("src/main/res")

    private val defaultFiles =
        res
            .listFiles { f -> f.isDirectory && f.name == "values" }
            .orEmpty()
            .flatMap { dir ->
                dir.listFiles { f -> f.name.startsWith("strings") && f.extension == "xml" }.orEmpty().toList()
            }

    private fun keysOf(files: List<File>): Set<String> =
        files
            .flatMap { file ->
                val text = file.readText()
                Regex("""<(string|plurals|string-array) name="([^"]+)"""").findAll(text).map {
                    it.groupValues[1] + ":" +
                        it.groupValues[2]
                }
            }.toSet()

    /** Every id the source code refers to, as `string:name` or `plurals:name`. */
    private fun referenced(): Set<String> =
        main
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                val text = file.readText()
                val strings =
                    Regex(
                        """R\.string\.([a-zA-Z0-9_]+)""",
                    ).findAll(text).map { "string:" + it.groupValues[1] }
                val plurals =
                    Regex("""R\.plurals\.([a-zA-Z0-9_]+)""").findAll(text).map {
                        "plurals:" +
                            it.groupValues[1]
                    }
                (strings + plurals).toList()
            }.toSet()

    @Test
    fun `every string the code asks for exists in the default language`() {
        val default = keysOf(defaultFiles)
        val missing = referenced() - default
        assertTrue(missing.isEmpty(), "strings referenced but not defined: ${missing.sorted()}")
    }

    @Test
    fun `no translated file invents a key the default language does not have`() {
        val default = keysOf(defaultFiles)
        val locales = res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }.orEmpty()
        assertTrue(locales.isNotEmpty(), "no translations found")
        val orphans = mutableListOf<String>()
        for (dir in locales) {
            for (file in dir.listFiles { f -> f.name.startsWith("strings") && f.extension == "xml" }.orEmpty()) {
                for (key in keysOf(listOf(file)) - default) orphans += "${file.path}: $key"
            }
        }
        assertTrue(orphans.isEmpty(), "translated keys with no default:\n" + orphans.joinToString("\n"))
    }

    @Test
    fun `screens do not carry their own prose`() {
        // A literal inside Text("…") or contentDescription = "…" is text a translator can never see.
        // Lines that build the string from a resource are fine and are skipped.
        val screens = listOf("/ui/", "/room/", "/rollcall/")
        val offenders = mutableListOf<String>()
        main
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { f -> screens.any { f.path.replace('\\', '/').contains(it) } }
            .forEach { file ->
                file.readLines().forEachIndexed { i, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (line.contains("stringResource") ||
                        line.contains("R.string") ||
                        line.contains("R.plurals")
                    ) {
                        return@forEachIndexed
                    }
                    // The literal itself, so a number or a bare interpolation (`Text("${i + 1}")`) is
                    // not mistaken for prose: only a literal with a word in it needs a translator.
                    val literals =
                        listOf(
                            Regex("""\bText\(\s*["]([^"]*)["]"""),
                            Regex("""\bcontentDescription\s*=\s*["]([^"]*)["]"""),
                        ).mapNotNull { it.find(line)?.groupValues?.get(1) }
                    // An interpolation is a value, not prose: `Text("$present")` shows a number.
                    val words = literals.map { it.replace(Regex("""\$\{[^}]*}|\$[A-Za-z_][A-Za-z0-9_]*"""), "") }
                    if (words.any { it.any { c -> c.isLetter() } }) {
                        offenders += "${file.path}:${i + 1}: $trimmed"
                    }
                }
            }
        assertTrue(offenders.isEmpty(), "user-facing text must come from strings.xml:\n" + offenders.joinToString("\n"))
    }

    @Test
    fun `the shipped translations cover the main table`() {
        val english = keysOf(defaultFiles)
        assertTrue(english.size > 100, "the default string table looks empty: ${english.size}")
        for (dir in res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }.orEmpty()) {
            val translated =
                keysOf(
                    dir
                        .listFiles { f ->
                            f.name.startsWith("strings") && f.extension == "xml"
                        }.orEmpty()
                        .toList(),
                )
            assertTrue(
                translated.size >= english.size / 2,
                "${dir.name} translates only ${translated.size} of ${english.size} keys",
            )
        }
    }
}
