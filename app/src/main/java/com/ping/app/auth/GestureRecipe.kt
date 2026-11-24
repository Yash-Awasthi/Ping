package com.ping.app.auth

/**
 * Turns a saved gesture's shown [CustomGesture.labels] back into words a person can say.
 *
 * A two-pose password has to be shareable without handing over the matching code: the code is the
 * secret, the pose names are not. Sharing therefore speaks the labels ("Fist, then Peace") and
 * drops every emoji, arrow and keycap the capture screen added, because those do not survive being
 * read out or pasted into a chat.
 */
object GestureRecipe {

    private const val THEN = ", then "

    /** The recipe in order: "Fist, then Peace". Blank labels are skipped, never replaced with a code. */
    fun spoken(labels: List<String>): String =
        labels
            .map(::spokenName)
            .filter { it.isNotBlank() }
            .joinToString(THEN)

    /** One label with its symbols removed and its spacing collapsed; the words stay untouched. */
    fun spokenName(label: String): String =
        label
            .filter { it.isLetterOrDigit() || it == ' ' || it == ':' || it == '\'' || it == '-' }
            .replace(Regex("\\s+"), " ")
            .trim()
}
