// SPDX-License-Identifier: MIT
package com.ping.app.capture

import java.util.Locale

/** One attempt: the pose the person meant and the pose Ping read. Both are pose ids. */
data class RecognitionTrial(
    val expected: String,
    val recognised: String,
)

/**
 * A rate kept as its count and denominator. [toString] shows the exact fraction next to a
 * two-decimal percentage, so rounding never hides a count; zero trials render as "no data",
 * never as 0%.
 */
data class Rate(
    val count: Int,
    val trials: Int,
) {
    val hasData: Boolean get() = trials > 0

    val value: Double get() = if (trials == 0) 0.0 else count.toDouble() / trials

    override fun toString(): String = if (!hasData) NO_DATA else "$count/$trials (${percent()}%)"

    fun percent(): String = String.format(Locale.ROOT, "%.2f", 100.0 * value)

    companion object {
        const val NO_DATA = "no data"
    }
}

/** One gesture's errors: rejects among its own trials, accepts among everyone else's. */
data class GestureRates(
    val gesture: String,
    val falseRejectRate: Rate,
    val falseAcceptRate: Rate,
)

/**
 * False-accept / false-reject statistics for a labelled capture run. FRR is a gesture's own
 * failures over its genuine trials; FAR is the times another gesture was read as it over all
 * impostor trials. Overall rows pool the counts instead of averaging percentages.
 */
class ThresholdReport private constructor(
    val rows: List<GestureRates>,
    val falseReject: Rate,
    val falseAccept: Rate,
    val subjects: Int,
) {
    /** A run below [CaptureSet.MIN_SUBJECTS] people is not a rate, and [markdown] says so. */
    val isPublishable: Boolean get() = subjects >= CaptureSet.MIN_SUBJECTS

    /**
     * A markdown table with totals, ready to paste into docs, or a refusal when fewer than
     * [CaptureSet.MIN_SUBJECTS] people took part. A percentage from four people is a story.
     */
    fun markdown(): String {
        if (!isPublishable) {
            return "No rates published: $subjects subjects, minimum ${CaptureSet.MIN_SUBJECTS}."
        }
        val lines =
            mutableListOf(
                "| Gesture | Genuine trials | False rejects | FRR | Impostor trials | False accepts | FAR |",
                "| --- | ---: | ---: | --- | ---: | --- | --- |",
            )
        rows.forEach { rates ->
            lines +=
                formatRow(
                    rates.gesture,
                    rates.falseRejectRate.trials,
                    rates.falseRejectRate.count,
                    rates.falseRejectRate,
                    rates.falseAcceptRate.trials,
                    rates.falseAcceptRate.count,
                    rates.falseAcceptRate,
                )
        }
        lines +=
            formatRow(
                "**Overall**",
                falseReject.trials,
                falseReject.count,
                falseReject,
                falseAccept.trials,
                falseAccept.count,
                falseAccept,
            )
        return lines.joinToString("\n")
    }

    private fun formatRow(
        gesture: String,
        genuineTrials: Int,
        rejects: Int,
        frr: Rate,
        impostorTrials: Int,
        accepts: Int,
        far: Rate,
    ): String = "| $gesture | $genuineTrials | $rejects | $frr | $impostorTrials | $accepts | $far |"

    companion object {
        /**
         * Counts [trials] by expected and recognised pose. [gestures] adds rows for poses that
         * were never attempted, so a missing gesture is reported as no data rather than omitted.
         */
        fun from(
            trials: List<RecognitionTrial>,
            subjects: Int,
            gestures: Collection<String> = emptyList(),
        ): ThresholdReport {
            val clean =
                trials.mapNotNull { trial ->
                    val expected = trial.expected.trim()
                    val recognised = trial.recognised.trim()
                    if (expected.isEmpty() || recognised.isEmpty()) null else expected to recognised
                }
            val names =
                (clean.flatMap { listOf(it.first, it.second) } + gestures.map { it.trim() })
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
            val rows =
                names.map { gesture ->
                    val genuine = clean.count { it.first == gesture }
                    val rejects = clean.count { it.first == gesture && it.second != gesture }
                    val impostor = clean.count { it.first != gesture }
                    val accepts = clean.count { it.first != gesture && it.second == gesture }
                    GestureRates(gesture, Rate(rejects, genuine), Rate(accepts, impostor))
                }
            val rejects = clean.count { it.first != it.second }
            val impostorTrials = rows.sumOf { it.falseAcceptRate.trials }
            return ThresholdReport(
                rows = rows,
                falseReject = Rate(rejects, clean.size),
                falseAccept = Rate(rejects, impostorTrials),
                subjects = subjects,
            )
        }
    }
}
