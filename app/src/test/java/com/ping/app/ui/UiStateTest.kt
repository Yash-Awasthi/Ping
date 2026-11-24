package com.ping.app.ui

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The contract every screen relies on: one Loading, then data or a failure. */
class UiStateTest {
    @Test
    fun `a finite flow is loading then ready`() =
        runBlocking {
            val states = flowOf(7).asUiState().toList()
            assertEquals(listOf(UiState.Loading, UiState.Ready(7)), states)
        }

    @Test
    fun `empty data is ready, not failed`() =
        runBlocking {
            val states = flowOf(emptyList<String>()).asUiState().toList()
            assertEquals(listOf(UiState.Loading, UiState.Ready(emptyList<String>())), states)
        }

    @Test
    fun `a throwing flow is loading then failed with the cause`() =
        runBlocking {
            val cause = IllegalStateException("database closed")
            val states = flow<Int> { throw cause }.asUiState().toList()

            assertEquals(2, states.size)
            assertEquals(UiState.Loading, states[0])
            assertTrue(states[1] is UiState.Failed)
            assertEquals(cause, (states[1] as UiState.Failed).cause)
        }
}
