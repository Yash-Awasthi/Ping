// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

/** The two dialogs the roll-call screen opens: seating import and the per-student editor. */
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.ui.theme.LocalPingAccents

/** Imports what the teacher types, previews the room it describes, and applies or clears it. */
@Composable
internal fun SeatingImportDialog(
    current: SeatingPlan?,
    onApply: (SeatingPlan) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(current?.let(Seating::export).orEmpty()) }
    val parsed = remember(text) { Seating.parse(text) }
    val ok = parsed as? SeatingParse.Ok
    val preview =
        when (parsed) {
            is SeatingParse.Ok ->
                stringResource(R.string.seating_preview_ok, parsed.plan.rows, parsed.plan.columns, parsed.plan.placed)
            is SeatingParse.Failed -> stringResource(seatingProblemText(parsed.problem), parsed.detail)
        }
    val dialogDescription = stringResource(R.string.seating_dialog_desc)
    val previewDescription = stringResource(R.string.seating_preview_desc, preview)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.seating_title)) },
        text = {
            Column(Modifier.semantics { contentDescription = dialogDescription }) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(Seating.MAX_TEXT) },
                    label = { Text(stringResource(R.string.seating_input_label)) },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = previewDescription },
                )
                Text(
                    stringResource(R.string.seating_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { ok?.let { onApply(it.plan) } }, enabled = ok != null) {
                Text(stringResource(R.string.seating_apply))
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.seating_clear), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

private fun seatingProblemText(problem: SeatingProblem): Int =
    when (problem) {
        SeatingProblem.EMPTY -> R.string.seating_problem_empty
        SeatingProblem.BAD_SIZE -> R.string.seating_problem_bad_size
        SeatingProblem.ZERO_SIZE -> R.string.seating_problem_zero
        SeatingProblem.TOO_LARGE -> R.string.seating_problem_too_large
        SeatingProblem.BAD_ROLL -> R.string.seating_problem_bad_roll
        SeatingProblem.DUPLICATE_ROLL -> R.string.seating_problem_duplicate
    }

@Composable
internal fun EditStudentDialog(
    student: Student,
    present: Int,
    sessions: Int,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(student.name) }
    var confirmRemove by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(student.roll) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(RollCallProtocol.MAX_NAME) },
                    label = { Text(stringResource(R.string.contact_label_name)) },
                    singleLine = true,
                )
                if (sessions > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.roll_rate,
                            sessions,
                            present,
                            sessions,
                            present * 100 / sessions,
                        ),
                    )
                    LinearProgressIndicator(
                        progress = { present.toFloat() / sessions },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = rateColor(present.toFloat() / sessions, LocalPingAccents.current),
                    )
                }
                TextButton(onClick = { if (confirmRemove) onRemove() else confirmRemove = true }) {
                    Text(
                        stringResource(if (confirmRemove) R.string.roll_remove_confirm else R.string.roll_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
