package com.ping.app.ui.practice

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ping.app.R
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.components.SectionLabel
import kotlinx.coroutines.flow.StateFlow

// Views for the hold-steady line and the per-gesture score list. Split from PracticeScreen so that
// file stays within the source size cap; the state and scoring stay in HoldSteady and PracticeScore.

/**
 * The hold-steady line under the live pose card. It reads the per-frame phase itself, so the
 * rest of the screen does not recompose on every camera frame.
 */
@Composable
internal fun HoldSteadyLine(hold: StateFlow<HoldSteady.Phase>) {
    val phase by hold.collectAsStateWithLifecycle()
    val text =
        when (val current = phase) {
            is HoldSteady.Phase.NoPose -> stringResource(R.string.practice_hold_no_pose)
            is HoldSteady.Phase.Changing -> stringResource(R.string.practice_hold_changing)
            is HoldSteady.Phase.Filling ->
                stringResource(R.string.practice_hold_filling, HoldSteady.percent(current.frames))
            is HoldSteady.Phase.Held -> stringResource(R.string.practice_hold_held)
        }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** At most this many scored gestures, ready ones first, so the list stays compact. */
private const val SCORE_ROWS = 8

/** The word for a verdict; colour is never the only signal. */
@Composable
private fun verdictText(verdict: GestureVerdict): String =
    when (verdict) {
        GestureVerdict.PASS -> stringResource(R.string.practice_score_pass)
        GestureVerdict.FAIL -> stringResource(R.string.practice_score_fail)
        GestureVerdict.NOT_TRIED -> stringResource(R.string.practice_score_not_tried)
    }

/**
 * A compact per-gesture pass/fail list, plus one line on whether the chosen drill target is ready
 * for a real swap. The matrix stays the separate view of which readings are confused.
 */
@Composable
internal fun PracticeScoreCard(
    rows: List<PracticeScoreRow>,
    targetLabel: String?,
    targetVerdict: GestureVerdict?,
    names: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    PingCard(modifier) {
        SectionLabel(stringResource(R.string.practice_score_title))
        Text(
            text = stringResource(R.string.practice_score_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.practice_score_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            rows.take(SCORE_ROWS).forEach { row ->
                val name = names[row.gesture] ?: row.label
                val verdict = verdictText(row.verdict)
                val spoken =
                    pluralStringResource(
                        R.plurals.practice_score_row_talkback,
                        row.passes,
                        name,
                        verdict,
                        row.passes,
                        row.attempts,
                    )
                Row(
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = verdict,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.practice_score_counts, row.passes, row.attempts),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (targetLabel == null || targetVerdict == null) {
            Text(
                text = stringResource(R.string.practice_score_no_target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val verdict = verdictText(targetVerdict)
            Text(
                text =
                    stringResource(
                        when (targetVerdict) {
                            GestureVerdict.PASS -> R.string.practice_score_ready
                            GestureVerdict.FAIL -> R.string.practice_score_not_ready
                            GestureVerdict.NOT_TRIED -> R.string.practice_score_untried
                        },
                        targetLabel,
                        verdict,
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
