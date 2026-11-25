package com.ping.app.auth

import com.ping.app.R
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every pose the code space can produce gets a name. The label never takes part in matching — two
 * phones compare the code, not the text — but a pose that renders as a blank string or throws is a
 * user staring at nothing, so the whole table is walked here. String ids are resolved by reflection
 * over the generated `R` class: a missing branch then shows up as "unmapped id" instead of passing
 * because the assertion looked for a name that was never rendered.
 */
class GestureNamesTest {
    private val names: Map<Int, String> = resourceNames()

    private fun nameOf(id: Int) = names[id] ?: error("unmapped string id $id")

    private val text =
        object : GestureNames.Text {
            override fun get(
                id: Int,
                args: Array<out Any>,
            ) = nameOf(id) + args.joinToString("", "[", "]") { it.toString() }

            override fun plural(
                id: Int,
                count: Int,
                vararg args: Any,
            ) = nameOf(id) + args.joinToString("", "[", "]") { it.toString() }
        }

    @Test
    fun `every finger mask, direction and hand is named`() {
        for (mask in 0..0b11111) {
            for (dir in 0..3) {
                for (hand in listOf(null, GestureFingerprint.Hand.LEFT, GestureFingerprint.Hand.RIGHT)) {
                    val label = GestureNames.label(fp(mask, dir).copy(hand = hand), text)
                    assertTrue(label.isNotBlank(), "mask=$mask dir=$dir hand=$hand rendered blank")
                }
            }
        }
    }

    @Test
    fun `pinch, gaps, palm and crossed each change the name`() {
        val peace = fp(0b00110, 0)
        assertTrue(GestureNames.label(peace, text).contains("gesture_peace"))

        val crossed = GestureNames.label(peace.copy(crossed = true), text)
        assertTrue(crossed.contains("🤞") && crossed.contains("gesture_crossed"), crossed)

        val pinched = GestureNames.label(fp(0b11111, 0).copy(pinch = true), text)
        assertTrue(pinched.contains("gesture_ok"), pinched)

        val spread = GestureNames.label(fp(0b11111, 0).copy(gaps = 0b111), text)
        assertTrue(spread.contains("gesture_spread"), spread)

        val away = GestureNames.label(fp(0b11111, 0).copy(palm = GestureFingerprint.Palm.AWAY), text)
        assertTrue(away.contains("gesture_back_of_hand"), away)
    }

    @Test
    fun `a motion keeps the fingers in the name`() {
        for (motion in GestureFingerprint.Motion.entries) {
            val label = GestureNames.label(fp(0b00110, 0).copy(motion = motion), text)
            assertTrue(label.contains(nameOf(motion.text)), "motion=$motion -> $label")
        }
    }

    @Test
    fun `a hand side and a partner are prefixed without losing the pose`() {
        val peace = fp(0b00110, 0)

        val sided = GestureNames.label(peace.copy(hand = GestureFingerprint.Hand.LEFT), text)
        assertTrue(sided.contains("gesture_sided"), sided)
        assertTrue(sided.contains("gesture_hand_left"), sided)

        val together = GestureNames.label(peace.copy(partner = peace.fingerMask), text)
        assertTrue(together.startsWith("👏 "), together)
        assertTrue(together.contains("gesture_both_hands"), together)
    }

    @Test
    fun `the guide lists only poses that render`() {
        assertTrue(GestureNames.guide.isNotEmpty())
        GestureNames.guide.forEach { entry ->
            assertTrue(entry.emoji.isNotBlank(), "entry ${entry.name} has no emoji")
            assertTrue(nameOf(entry.name).isNotBlank())
        }
    }

    private fun fp(
        mask: Int,
        dir: Int,
    ) = GestureFingerprint(mask, dir)

    private companion object {
        /** Every string and plural id in the app, by field name, so no lookup can silently miss. */
        fun resourceNames(): Map<Int, String> =
            buildMap {
                for (cls in listOf(R.string::class.java, R.plurals::class.java)) {
                    for (field in cls.fields) {
                        runCatching { field.getInt(null) }.getOrNull()?.let { put(it, field.name) }
                    }
                }
            }
    }
}
