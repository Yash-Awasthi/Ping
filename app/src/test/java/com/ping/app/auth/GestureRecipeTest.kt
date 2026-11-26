package com.ping.app.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A saved two-pose password is shared by saying the pose names, never by showing the code that
 * matches it. The code is the secret; the words are what the other person repeats back.
 */
class GestureRecipeTest {

    @Test
    fun `a two-pose recipe is spoken as names in order`() {
        val gesture = CustomGesture("Travel", listOf("F31A0", "F2A1"), listOf("✊ Fist", "✌️ Peace"))
        assertEquals("Fist, then Peace", gesture.spokenRecipe())
    }

    @Test
    fun `the shared words never contain the matching code`() {
        val codes = listOf("F31A0", "F2A1", "T1A2P")
        val gesture = CustomGesture("Travel", codes, listOf("✊ Fist", "✌️ Peace"))
        val spoken = gesture.spokenRecipe()
        codes.forEach { assertFalse(spoken.contains(it), "spoken recipe leaked the code $it") }
        assertFalse(spoken.contains("+"), spoken)
    }

    @Test
    fun `emoji, arrows and keycaps are dropped but the words stay`() {
        assertEquals("Both hands: Fist", GestureRecipe.spokenName("👏 Both hands: ✊ Fist"))
        assertEquals("Pointing right", GestureRecipe.spokenName("👉 Pointing right"))
        assertEquals("3 Three fingers", GestureRecipe.spokenName("3️⃣ Three fingers"))
        assertEquals("OK", GestureRecipe.spokenName("👌 OK"))
    }

    @Test
    fun `a one-pose recipe has no then`() {
        assertEquals("Fist", GestureRecipe.spoken(listOf("✊ Fist")))
    }

    @Test
    fun `a blank label does not become a code or an empty step`() {
        assertEquals("Fist", GestureRecipe.spoken(listOf("✊ Fist", "")))
        assertEquals("", GestureRecipe.spoken(emptyList()))
    }

    @Test
    fun `every character shared is plain text`() {
        val spoken = GestureRecipe.spoken(listOf("✊ Fist", "🖖 Vulcan salute"))
        assertTrue(spoken.all { it.code in 32..126 }, spoken)
    }
}
