package com.ping.app.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The gesture code is the PAKE password, so two gestures that Ping means to tell apart must never
 * share a code. These are property checks over a generated corpus rather than a handful of poses:
 * every collision found is reported with both fingerprints, which is what makes a failure readable.
 */
class GestureCodePropertyTest {

    private val palms = GestureFingerprint.Palm.entries
    private val hands = listOf(null, GestureFingerprint.Hand.LEFT, GestureFingerprint.Hand.RIGHT)
    private val motions = GestureFingerprint.Motion.entries

    private fun static(
        mask: Int,
        angle: Int,
        gaps: Int,
        pinch: Boolean,
        crossed: Boolean,
        palm: Int,
        hand: Int,
        partner: Int?,
    ) = GestureFingerprint(
        fingerMask = mask,
        angleBucket = angle,
        gaps = gaps,
        pinch = pinch,
        crossed = crossed,
        palm = palms[palm],
        hand = hands[hand],
        partner = partner,
    )

    private fun <T> collisions(
        items: List<T>,
        code: (T) -> String,
    ): List<String> = items.groupBy(code).filterValues { it.size > 1 }.map { (c, same) -> "$c <- $same" }

    @Test
    fun `no two static gestures in the whole mask and angle space share a code`() {
        val corpus = ArrayList<GestureFingerprint>()
        for (mask in 0..31) {
            for (angle in 0..3) {
                for (pinch in listOf(false, true)) {
                    for (crossed in listOf(false, true)) {
                        for (palm in palms.indices) {
                            corpus += static(mask, angle, 0, pinch, crossed, palm, 0, null)
                        }
                    }
                }
            }
        }
        assertEquals(32 * 4 * 2 * 2 * 4, corpus.size)
        val clashes = collisions(corpus) { it.code }
        assertTrue(clashes.isEmpty(), "codes share a code: ${clashes.take(5)}")
    }

    @Test
    fun `gaps, hands and partners keep their own codes`() {
        val corpus = ArrayList<GestureFingerprint>()
        for (mask in 0..31) {
            for (gaps in 0..7) {
                for (hand in hands.indices) {
                    for (partner in listOf(null, 0, 7, 31)) {
                        corpus += static(mask, 1, gaps, false, false, 0, hand, partner)
                    }
                }
            }
        }
        assertEquals(32 * 8 * 3 * 4, corpus.size)
        val clashes = collisions(corpus) { it.code }
        assertTrue(clashes.isEmpty(), "codes collide: ${clashes.take(5)}")
    }

    @Test
    fun `a motion keeps only the mask, the motion, the hand and the partner`() {
        // Documented behaviour: a moving hand wobbles in angle, gaps, pinch and palm, so [withMotion]
        // drops them. What must still separate is the finger mask, the motion itself and any partner.
        val rnd = Random(41)
        for (motion in motions) {
            val a = GestureFingerprint(fingerMask = 3, angleBucket = 0, motion = motion)
            val b =
                GestureFingerprint(
                    fingerMask = 3,
                    angleBucket = 2,
                    gaps = 7,
                    pinch = true,
                    crossed = true,
                    palm = palms[2],
                    motion = motion,
                )
            assertEquals(a.code, b.code, "a motion code must ignore the wobbling fields")
            assertEquals(GestureFingerprint(fingerMask = 3, angleBucket = 1).withMotion(motion).code, a.code)
        }
        val corpus = ArrayList<GestureFingerprint>()
        for (mask in 0..31) {
            for (motion in motions) {
                for (hand in hands.indices) {
                    for (partner in listOf(null, 0, 5, 31)) {
                        corpus +=
                            GestureFingerprint(
                                fingerMask = mask,
                                angleBucket = rnd.nextInt(4),
                                motion = motion,
                                hand = hands[hand],
                                partner = partner,
                            )
                    }
                }
            }
        }
        assertEquals(32 * motions.size * 3 * 4, corpus.size)
        val clashes = collisions(corpus) { it.code }
        assertTrue(clashes.isEmpty(), "motion codes collide: ${clashes.take(5)}")
    }

    @Test
    fun `a sequence joins without ever colliding`() {
        val pool =
            (0..31).map { mask ->
                static(
                    mask,
                    1,
                    0,
                    pinch = mask and 1 == 1,
                    crossed = mask and 2 == 2,
                    palm = 0,
                    hand = 0,
                    partner = null,
                ).code
            }
        val singles = collisions(pool) { it }
        assertTrue(singles.isEmpty(), "the pool itself repeats: $singles")

        // Two-step sequences from the pool: 32 * 32 ordered pairs must all differ.
        val pairs = ArrayList<String>()
        for (a in pool) for (b in pool) pairs += GestureFingerprint.sequenceCode(listOf(a, b))
        assertEquals(32 * 32, pairs.size)
        assertTrue(pairs.toSet().size == pairs.size, "sequences collide: ${collisions(pairs) { it }.take(3)}")

        // A single step must not read like a two-step one, so the '+ ' separator cannot be spoofed.
        assertTrue(pairs.none { it in pool }, "a joined sequence looks like a single gesture")
    }
}
