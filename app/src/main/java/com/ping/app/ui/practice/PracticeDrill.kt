package com.ping.app.ui.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.components.SectionLabel

/** Matrix ids for saved gestures, so a custom name can never collide with a built-in pose id. */
internal const val CUSTOM_TARGET_PREFIX = "custom:"

/**
 * One gesture a drill can target. [codes] are the fingerprint codes that count as this gesture,
 * which for a saved custom gesture is its step codes. A built-in pose has no stored code because
 * the app names a live fingerprint but never classifies it back to a library pose.
 */
data class DrillTarget(
    val id: String,
    val label: String,
    val codes: List<String> = emptyList(),
)

/**
 * Drill state machine, free of Android calls so it can be unit tested. The screen feeds exactly one
 * [onLocked] per locked pose, keyed on the fingerprint code rather than frames.
 */
class PracticeDrill {
    var target: DrillTarget? = null
        private set

    var running: Boolean = false
        private set

    /** Attempts recorded in the current drill; reset by [start]. */
    var recorded: Int = 0
        private set

    private var reference: String? = null

    /** Changes the target; ignored while running so a lock cannot land on a half-changed drill. */
    fun choose(target: DrillTarget) {
        if (running) return
        this.target = target
        recorded = 0
    }

    fun start(): Boolean {
        val chosen = target ?: return false
        if (running) return false
        reference = chosen.codes.firstOrNull()
        recorded = 0
        running = true
        return true
    }

    fun stop() {
        running = false
    }

    /**
     * Scores one locked reading. Matching is fingerprint code equality, the key a swap compares.
     * A saved gesture passes when the locked code is one of its step codes. A named pose has no
     * stored code, so the first lock after start sets [reference] and passes by definition.
     *
     * A pass is recorded as the target id so it lands on the matrix diagonal; a miss keeps the read
     * code as the actual gesture, with its shown label for the grid.
     */
    fun onLocked(
        code: String,
        label: String,
    ): PracticeAttempt? {
        if (!running) return null
        val chosen = target ?: return null
        if (code.isBlank()) return null
        val accepted =
            if (chosen.codes.isEmpty()) {
                val expected = reference
                if (expected == null) {
                    reference = code
                    true
                } else {
                    expected == code
                }
            } else {
                code in chosen.codes
            }
        recorded++
        return PracticeAttempt(
            expected = chosen.id,
            actual = if (accepted) chosen.id else code,
            accepted = accepted,
            expectedLabel = chosen.label,
            actualLabel = if (accepted) chosen.label else label,
        )
    }
}

/** The drill controls: the chosen gesture, the running count, and start/stop/next. */
@Composable
fun PracticeDrillCard(
    target: String?,
    running: Boolean,
    recorded: Int,
    onNext: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PingCard(modifier) {
        SectionLabel(stringResource(R.string.practice_drill_title))
        Text(
            text = stringResource(R.string.practice_drill_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text =
                    if (target == null) {
                        stringResource(R.string.practice_drill_pick)
                    } else {
                        stringResource(R.string.practice_drill_target, target)
                    },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.practice_drill_count, recorded),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onNext, enabled = !running) {
                    Text(stringResource(R.string.practice_drill_next))
                }
                Button(onClick = onToggle, enabled = running || target != null) {
                    Text(stringResource(if (running) R.string.practice_drill_stop else R.string.practice_drill_start))
                }
            }
        }
        Text(
            text = stringResource(R.string.practice_drill_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
