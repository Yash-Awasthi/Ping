// SPDX-License-Identifier: MIT
package com.ping.app.capture

import com.ping.app.capture.CaptureSample.Hand
import com.ping.app.capture.CaptureSample.Lighting
import com.ping.app.capture.CaptureSample.SkinTone

/** Text that is not a capture file at all: empty, wrong field count, bad enum tag or number. */
class CaptureFormatException(
    message: String,
) : IllegalArgumentException(message)

/** Result of [CaptureSet.validate]; publishable only when every rule passed. */
data class ValidationReport(
    val problems: List<String>,
) {
    val isPublishable: Boolean get() = problems.isEmpty()
}

/**
 * A landmark-only capture set. The line format keeps one sample per line:
 *
 *     subject gesture hand lighting tone x,y,z x,y,z ...
 *
 * Blank lines and lines starting with '#' are ignored. The fields are the opaque subject id, a
 * pose id from [CaptureSample.knownGestures], the hand tag, the lighting tag, the skin-tone tag,
 * then 21 or 42 landmark tokens (x,y,z comma-separated, whitespace-separated between points).
 */
class CaptureSet(
    val samples: List<CaptureSample>,
) {

    /** Distinct people in the set; a rate below [MIN_SUBJECTS] is not publishable. */
    val subjectCount: Int get() = samples.map { it.subject }.distinct().size

    fun serialize(): String = (listOf(HEADER) + samples.map(::line)).joinToString("\n")

    private fun line(sample: CaptureSample): String {
        val fields =
            listOf(
                sample.subject,
                sample.gesture,
                sample.hand.tag,
                sample.lighting.tag,
                sample.skinTone.tag,
            )
        val points = sample.landmarks.chunked(3).joinToString(" ") { it.joinToString(",") }
        return fields.joinToString(" ") + " " + points
    }

    /**
     * Checks every sample, then the coverage a published set needs. All failures are returned so
     * a recorder learns every missing requirement in one pass, not one restart per rule.
     */
    fun validate(): ValidationReport {
        val problems = mutableListOf<String>()
        if (samples.isEmpty()) problems += "no samples"
        samples.forEachIndexed { index, sample ->
            val where = "sample ${index + 1}"
            if (sample.subject.isBlank()) problems += "$where: subject id is blank"
            if (sample.gesture !in CaptureSample.knownGestures) {
                problems += "$where: unknown gesture '${sample.gesture}'"
            }
            if (sample.landmarks.size % 3 != 0) {
                problems += "$where: landmark count ${sample.landmarks.size} is not x,y,z triples"
            }
            if (sample.points != sample.hand.points) {
                problems +=
                    "$where: ${sample.points} landmarks do not match ${sample.hand.tag} hand " +
                    "(expected ${sample.hand.points})"
            }
            sample.landmarks.forEachIndexed { i, value ->
                val point = i / 3 + 1
                when {
                    !value.isFinite() -> problems += "$where: landmark $point ${axis(i)} is not finite"
                    value < 0f || value > 1f -> problems += "$where: landmark $point ${axis(i)} is outside 0..1"
                }
            }
        }

        val subjects = subjectCount
        if (subjects < MIN_SUBJECTS) {
            problems += "needs at least $MIN_SUBJECTS distinct subjects, has $subjects"
        }
        val tones = samples.map { it.skinTone }.distinct().size
        if (tones < MIN_TONES) {
            problems += "needs at least $MIN_TONES skin-tone buckets, has $tones"
        }
        val lighting = samples.map { it.lighting }.distinct().size
        if (lighting < MIN_LIGHTING) {
            problems += "needs at least $MIN_LIGHTING lighting conditions, has $lighting"
        }
        return ValidationReport(problems)
    }

    private fun axis(index: Int): String =
        when (index % 3) {
            0 -> "x"
            1 -> "y"
            else -> "z"
        }

    companion object {
        private const val HEADER = "# ping-capture v1"
        private const val FIELDS = 5
        internal const val MIN_SUBJECTS = 5
        private const val MIN_TONES = 3
        private const val MIN_LIGHTING = 2
        private val WHITESPACE = Regex("\\s+")

        /** Throws [CaptureFormatException] rather than returning a partial set from broken text. */
        fun parse(text: String): CaptureSet {
            if (text.isBlank()) throw CaptureFormatException("empty capture set")
            val samples = mutableListOf<CaptureSample>()
            text.lineSequence().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val at = "line ${index + 1}"
                val fields = line.split(WHITESPACE)
                if (fields.size <= FIELDS) {
                    throw CaptureFormatException("$at: expected landmarks after $FIELDS fields")
                }
                val points = fields.size - FIELDS
                if (points != 21 && points != 42) {
                    throw CaptureFormatException("$at: expected 21 or 42 landmarks, got $points")
                }
                val hand = Hand.of(fields[2]) ?: throw CaptureFormatException("$at: unknown hand '${fields[2]}'")
                val lighting =
                    Lighting.of(fields[3]) ?: throw CaptureFormatException("$at: unknown lighting '${fields[3]}'")
                val tone = SkinTone.of(fields[4]) ?: throw CaptureFormatException("$at: unknown tone '${fields[4]}'")
                val landmarks = ArrayList<Float>(points * 3)
                for (j in FIELDS until fields.size) {
                    val parts = fields[j].split(',')
                    if (parts.size != 3) {
                        throw CaptureFormatException("$at: landmark ${j - FIELDS + 1} is not x,y,z")
                    }
                    for (part in parts) {
                        landmarks +=
                            part.toFloatOrNull()
                                ?: throw CaptureFormatException("$at: '$part' is not a number")
                    }
                }
                samples += CaptureSample(fields[0], fields[1], hand, lighting, tone, landmarks)
            }
            if (samples.isEmpty()) throw CaptureFormatException("empty capture set")
            return CaptureSet(samples)
        }
    }
}
