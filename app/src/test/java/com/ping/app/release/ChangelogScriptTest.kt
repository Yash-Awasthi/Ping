package com.ping.app.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Runs `scripts/changelog.sh` the way the release workflow does, in a throwaway git repo, so the
 * "fail the release when the notes are missing" promise is checked and not just documented.
 */
class ChangelogScriptTest {

    @TempDir
    lateinit var dir: Path

    /** Gradle runs tests in the module directory. */
    private val script = File("../scripts/changelog.sh").canonicalFile

    private fun run(vararg command: String): Pair<Int, String> {
        val p = ProcessBuilder(command.toList())
            .directory(dir.toFile())
            .redirectErrorStream(true)
            .start()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor(120, TimeUnit.SECONDS)) { "${command.first()} did not finish" }
        return p.exitValue() to out
    }

    private fun git(vararg args: String) {
        val (code, out) = run("git", *args)
        check(code == 0) { "git ${args.joinToString(" ")} failed: $out" }
    }

    private fun sh(vararg args: String) = run("bash", script.path, *args)

    private fun repoWith(vararg subjects: String) {
        assumeTrue(script.isFile, "scripts/changelog.sh not found at ${script.path}")
        assumeTrue(run("bash", "-c", "true").first == 0, "no bash on PATH")
        File(dir.toFile(), "CHANGELOG.md").writeText("# Changelog\n\n## [0.1.0] - 2026-01-01\n\n- first\n")
        git("init", "-q", "-b", "master")
        git("config", "user.email", "t@t")
        git("config", "user.name", "t")
        git("add", "-A")
        git("commit", "-qm", "initial")
        git("tag", "-a", "v0.1.0", "-m", "first")
        subjects.forEachIndexed { i, subject ->
            File(dir.toFile(), "note$i.txt").writeText(subject)
            git("add", "-A")
            git("commit", "-qm", subject)
        }
    }

    @Test
    fun `a missing section fails the check`() {
        repoWith("fix: a thing")
        val (code, out) = sh("check", "0.2.0")
        assertEquals(1, code, out)
        assertTrue(out.contains("has no section for 0.2.0"), out)
    }

    @Test
    fun `an existing section is used as it stands`() {
        repoWith("fix: a thing")
        File(dir.toFile(), "CHANGELOG.md").appendText("\n## [0.2.0] - 2026-11-24\n\n### Fixed\n- hand-written\n")
        val (code, out) = sh("check", "0.2.0")
        assertEquals(0, code, out)
        val (printCode, body) = sh("print", "0.2.0")
        assertEquals(0, printCode)
        assertTrue(body.contains("hand-written"), body)
        assertTrue(!body.contains("a thing"), "the section wins over the commits: $body")
    }

    @Test
    fun `a missing section generates notes grouped by commit type`() {
        repoWith("feat(swap): add a tie-break", "fix: stop the stale frame", "m1.2.3: instrument the room hub")
        val (code, body) = sh("print", "0.2.0")
        assertEquals(0, code)
        assertTrue(body.contains("### Added\n- add a tie-break"), body)
        assertTrue(body.contains("### Fixed\n- stop the stale frame"), body)
        // A subject that is not a Conventional Commit still appears, so no commit is dropped.
        assertTrue(body.contains("- m1.2.3: instrument the room hub"), body)
        assertEquals(3, body.lines().count { it.startsWith("### ") }, "Added, Changed and Fixed exactly once: $body")
    }
}
