package com.ping.app.ui.practice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Where practice attempts live. The app uses [JsonDrillStore]; tests can use a fake. */
interface DrillStore {
    suspend fun load(): List<PracticeAttempt>

    suspend fun save(attempts: List<PracticeAttempt>)

    /** No persistence, for a caller without a file. */
    object None : DrillStore {
        override suspend fun load(): List<PracticeAttempt> = emptyList()

        override suspend fun save(attempts: List<PracticeAttempt>) = Unit
    }
}

/**
 * [DrillStore] over one app-private JSON file. A corrupt or unreadable file loads as empty rather
 * than breaking the practice screen, and both directions keep only the newest [MAX_ATTEMPTS].
 * File access runs on [Dispatchers.IO]; a mutex keeps the two calls from interleaving.
 */
class JsonDrillStore(
    private val file: File,
) : DrillStore {
    private val mutex = Mutex()
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    override suspend fun load(): List<PracticeAttempt> =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching { json.decodeFromString<List<StoredAttempt>>(file.readText()) }
                    .getOrNull()
                    .orEmpty()
                    .takeLast(MAX_ATTEMPTS)
                    .map { it.toAttempt() }
            }
        }

    override suspend fun save(attempts: List<PracticeAttempt>) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val kept = attempts.takeLast(MAX_ATTEMPTS).map { StoredAttempt.from(it) }
                // A failed write must not end the drill; the in-memory list stays the source of truth.
                runCatching { file.writeText(json.encodeToString(kept)) }
            }
        }
    }

    companion object {
        /** Oldest attempts fall off the front so the file stays small and the load stays quick. */
        const val MAX_ATTEMPTS = 500
    }
}

/** Wire shape. Kept separate so [PracticeAttempt] carries no serialization concerns. */
@Serializable
private data class StoredAttempt(
    val expected: String,
    val actual: String,
    val confidence: Float = 0f,
    val accepted: Boolean,
    val expectedLabel: String = "",
    val actualLabel: String = "",
) {
    fun toAttempt() =
        PracticeAttempt(
            expected = expected,
            actual = actual,
            confidence = confidence,
            accepted = accepted,
            expectedLabel = expectedLabel,
            actualLabel = actualLabel,
        )

    companion object {
        fun from(attempt: PracticeAttempt) =
            StoredAttempt(
                expected = attempt.expected,
                actual = attempt.actual,
                confidence = attempt.confidence,
                accepted = attempt.accepted,
                expectedLabel = attempt.expectedLabel,
                actualLabel = attempt.actualLabel,
            )
    }
}
