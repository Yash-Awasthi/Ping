package com.ping.app.ui.practice

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class DrillStoreTest {
    @TempDir
    lateinit var dir: Path

    private fun attempt(index: Int) =
        PracticeAttempt(
            expected = "fist",
            actual = "F$index",
            confidence = index / 10f,
            accepted = false,
            expectedLabel = "Fist",
            actualLabel = "Reading $index",
        )

    @Test
    fun `attempts round-trip through json`() =
        runBlocking {
            val store = JsonDrillStore(dir.resolve("attempts.json").toFile())
            val attempts = listOf(attempt(1), attempt(2))

            store.save(attempts)

            assertEquals(attempts, store.load())
        }

    @Test
    fun `a missing or corrupt file loads as empty`() =
        runBlocking {
            val missing = dir.resolve("missing.json").toFile()
            assertTrue(JsonDrillStore(missing).load().isEmpty())

            val corrupt = dir.resolve("corrupt.json").toFile()
            corrupt.writeText("{ this is not json")
            assertTrue(JsonDrillStore(corrupt).load().isEmpty())
        }

    @Test
    fun `the store keeps only the last 500 attempts`() =
        runBlocking {
            val store = JsonDrillStore(dir.resolve("attempts.json").toFile())

            store.save((1..501).map(::attempt))
            val loaded = store.load()

            assertEquals(JsonDrillStore.MAX_ATTEMPTS, loaded.size)
            assertEquals("F2", loaded.first().actual)
            assertEquals("F501", loaded.last().actual)
        }

    @Test
    fun `an in-memory fake keeps attempts in order`() =
        runBlocking {
            val fake = InMemoryDrillStore()
            val attempts = listOf(attempt(1), attempt(2))

            fake.save(attempts)

            assertEquals(attempts, fake.load())
        }

    private class InMemoryDrillStore(
        private var attempts: List<PracticeAttempt> = emptyList(),
    ) : DrillStore {
        override suspend fun load(): List<PracticeAttempt> = attempts

        override suspend fun save(attempts: List<PracticeAttempt>) {
            this.attempts = attempts.takeLast(JsonDrillStore.MAX_ATTEMPTS)
        }
    }
}
