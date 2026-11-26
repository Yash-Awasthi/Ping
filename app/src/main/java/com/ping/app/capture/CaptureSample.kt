// SPDX-License-Identifier: MIT
package com.ping.app.capture

import com.ping.app.auth.GestureLibrary

/**
 * One labelled landmark capture. [subject] is an opaque id assigned by the recorder, never a name;
 * no image, path or timestamp is kept. Coordinates are flattened x,y,z per point in 0..1, the
 * normalised space MediaPipe reports, so 21 points is one hand and 42 is both.
 */
data class CaptureSample(
    val subject: String,
    val gesture: String,
    val hand: Hand,
    val lighting: Lighting,
    val skinTone: SkinTone,
    val landmarks: List<Float>,
) {
    /** [points] is the landmark count the hand implies; it is part of the format, not a guess. */
    enum class Hand(
        val tag: String,
        val points: Int,
    ) {
        LEFT("left", 21),
        RIGHT("right", 21),
        BOTH("both", 42),
        ;

        companion object {
            fun of(tag: String): Hand? = entries.firstOrNull { it.tag == tag }
        }
    }

    /** Bright and dim are the two conditions a published set must cover. */
    enum class Lighting(
        val tag: String,
    ) {
        BRIGHT("bright"),
        DIM("dim"),
        ;

        companion object {
            fun of(tag: String): Lighting? = entries.firstOrNull { it.tag == tag }
        }
    }

    /** Opaque buckets A/B/C: coverage of three tones without storing a colour value. */
    enum class SkinTone(
        val tag: String,
    ) {
        A("a"),
        B("b"),
        C("c"),
        ;

        companion object {
            fun of(tag: String): SkinTone? = entries.firstOrNull { it.tag == tag }
        }
    }

    val points: Int get() = landmarks.size / 3

    companion object {
        /** Pose ids shared with the library and [com.ping.app.auth.GestureNames]; names stay display-only. */
        val knownGestures: Set<String> = GestureLibrary.poses.map { it.id }.toSet()
    }
}
