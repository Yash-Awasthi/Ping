package com.ping.app.ui

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * What a screen knows about its data at a given moment: still reading, read it, or the read failed.
 *
 * [Failed] is only for a repository that actually threw. Missing data is not a failure: an empty
 * address book is [Ready] with an empty list and an unknown contact is [Ready] with a null value, so
 * a screen can tell "nothing saved yet" from "could not read anything".
 */
sealed interface UiState<out T> {
    /** The first value has not arrived yet. */
    data object Loading : UiState<Nothing>

    /** The read finished; [value] is whatever the repository returned, including empty data. */
    data class Ready<out T>(
        val value: T,
    ) : UiState<T>

    /** The read threw; [cause] is kept for logs, not shown to the user. */
    data class Failed(
        val cause: Throwable? = null,
    ) : UiState<Nothing>
}

/** Emits [UiState.Loading] first, then one [UiState.Ready] per value, or [UiState.Failed] on an error. */
fun <T> Flow<T>.asUiState(): Flow<UiState<T>> =
    map<T, UiState<T>> { UiState.Ready(it) }
        .onStart { emit(UiState.Loading) }
        .catch { emit(UiState.Failed(it)) }

/** The data when ready, otherwise null. A null result is still Ready, not a missing state. */
val <T> UiState<T>.readyValue: T?
    get() =
        when (this) {
            is UiState.Ready -> value
            else -> null
        }
