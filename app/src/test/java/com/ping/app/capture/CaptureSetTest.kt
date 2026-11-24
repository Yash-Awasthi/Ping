// SPDX-License-Identifier: MIT
package com.ping.app.capture

import com.ping.app.capture.CaptureSample.Hand
import com.ping.app.capture.CaptureSample.Lighting
import com.ping.app.capture.CaptureSample.SkinTone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CaptureSetTest {
    private fun landmarks(points: Int = 21) = List(points * 3) { (it % 100) / 100f }

    private fun sample(
        subject: String = "s1",
        gesture: String = "fist",
        hand: Hand = Hand.LEFT,
        lighting: Lighting = Lighting.BRIGHT,
        tone: SkinTone = SkinTone.A,
        points: Int = hand.points,
    ) = CaptureSample(subject, gesture, hand, lighting, tone, landmarks(points))

    private fun minimal() =
        CaptureSet(
            listOf(
                sample("s1", tone = SkinTone.A),
                sample("s2", tone = SkinTone.B),
                sample("s3", tone = SkinTone.C),
                sample("s4", tone = SkinTone.A, lighting = Lighting.DIM),
                sample("s5", tone = SkinTone.B, lighting = Lighting.DIM),
            ),
        )

    @Test
    fun `a valid minimal set is publishable`() {
        val report = minimal().validate()
        assertTrue(report.isPublishable, report.problems.joinToString())
    }

    @Test
    fun `serialising then parsing keeps the samples`() {
        val set = minimal()
        assertEquals(set.samples, CaptureSet.parse(set.serialize()).samples)
    }

    @Test
    fun `too few subjects names the subject rule`() {
        val report = CaptureSet(minimal().samples.take(4)).validate()
        assertFalse(report.isPublishable)
        assertTrue(report.problems.any { it.contains("5 distinct subjects") }, report.problems.toString())
    }

    @Test
    fun `too few skin tones names the tone rule`() {
        val onlyTwo =
            minimal().samples.map {
                it.copy(skinTone = if (it.skinTone == SkinTone.C) SkinTone.A else it.skinTone)
            }
        val report = CaptureSet(onlyTwo).validate()
        assertFalse(report.isPublishable)
        assertTrue(report.problems.any { it.contains("3 skin-tone buckets") }, report.problems.toString())
    }

    @Test
    fun `one lighting condition names the lighting rule`() {
        val brightOnly = minimal().samples.map { it.copy(lighting = Lighting.BRIGHT) }
        val report = CaptureSet(brightOnly).validate()
        assertFalse(report.isPublishable)
        assertTrue(report.problems.any { it.contains("2 lighting conditions") }, report.problems.toString())
    }

    @Test
    fun `a zero byte file is rejected`() {
        val error = assertThrows(CaptureFormatException::class.java) { CaptureSet.parse("") }
        assertTrue(error.message!!.contains("empty"), error.message)
    }

    @Test
    fun `a truncated line is rejected`() {
        val error =
            assertThrows(CaptureFormatException::class.java) {
                CaptureSet.parse("s1 fist left bright a 0.1,0.2,0.3")
            }
        assertTrue(error.message!!.contains("21 or 42 landmarks"), error.message)
    }

    @Test
    fun `an unknown gesture and a coordinate outside the unit range are both reported`() {
        val bad =
            sample(gesture = "moonwalk")
                .copy(landmarks = landmarks().mapIndexed { i, v -> if (i == 0) 1.5f else v })
        val problems = CaptureSet(listOf(bad)).validate().problems
        assertTrue(problems.any { it.contains("unknown gesture 'moonwalk'") }, problems.toString())
        assertTrue(problems.any { it.contains("outside 0..1") }, problems.toString())
    }

    @Test
    fun `42 landmarks with one hand is reported`() {
        val problems = CaptureSet(listOf(sample(hand = Hand.LEFT, points = 42))).validate().problems
        assertTrue(problems.any { it.contains("do not match left hand") }, problems.toString())
    }
}
