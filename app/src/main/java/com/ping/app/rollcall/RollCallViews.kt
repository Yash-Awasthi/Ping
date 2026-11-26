// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

/**
 * The pieces the roll-call screen is built from: one seat, one row, the progress ring, the live
 * badge, and the two places a student is edited. Extracted from RollCallScreen so that the screen
 * itself stays about state wiring.
 */
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ping.app.R
import com.ping.app.ui.ConnectionState
import com.ping.app.ui.ConnectionStatusIndicator
import com.ping.app.ui.components.Avatar
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.theme.LocalPingAccents
import com.ping.app.ui.theme.PingAccents
import com.ping.app.utils.vibrateDouble
import kotlin.math.roundToInt

/** One seat in the class grid; it lights up the moment that student is marked. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SeatTile(
    student: Student,
    mark: Attendance?,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
) {
    val seat = SeatState.of(mark)
    val flagged = mark?.flagged == true
    val accents = LocalPingAccents.current
    val fill by animateColorAsState(
        when (seat) {
            SeatState.MISSING -> MaterialTheme.colorScheme.surfaceVariant
            SeatState.LATE -> accents.warning.copy(alpha = 0.3f)
            SeatState.PRESENT -> if (flagged) accents.errorFill else accents.successFill
        },
        animationSpec = tween(450),
        label = "seat",
    )
    val description =
        stringResource(
            when (seat) {
                SeatState.MISSING -> R.string.roll_seat_missing
                SeatState.LATE -> R.string.roll_seat_late
                SeatState.PRESENT -> R.string.roll_seat_present
            },
            student.name,
            student.roll,
        )
    // The label names the state this tap produces, not the one on screen now.
    val toggleLabel =
        stringResource(
            when (seat.next()) {
                SeatState.MISSING -> R.string.roll_action_mark_missing
                SeatState.LATE -> R.string.roll_action_mark_late
                SeatState.PRESENT -> R.string.roll_action_mark_present
            },
        )
    val editLabel = stringResource(R.string.roll_action_edit)
    Box(
        modifier =
            Modifier
                .aspectRatio(1f)
                .alpha(if (mark != null) 1f else 0.8f)
                .clip(MaterialTheme.shapes.medium)
                .background(fill)
                .border(
                    BorderStroke(
                        if (flagged || seat == SeatState.LATE) 2.dp else 1.dp,
                        when {
                            flagged -> accents.error
                            seat == SeatState.LATE -> accents.warning
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    MaterialTheme.shapes.medium,
                ).combinedClickable(
                    onClickLabel = toggleLabel,
                    onLongClickLabel = editLabel,
                    onClick = onToggle,
                    onLongClick = onLongPress,
                ).semantics { contentDescription = description }
                .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = student.roll.takeLast(4),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color =
                    when {
                        seat == SeatState.MISSING -> MaterialTheme.colorScheme.onSurface
                        seat == SeatState.LATE -> MaterialTheme.colorScheme.onSurface
                        flagged -> accents.onErrorFill
                        else -> accents.onSuccessFill
                    },
                maxLines = 1,
            )
            Text(
                text = student.name.substringBefore(' '),
                style = MaterialTheme.typography.labelSmall,
                color =
                    when {
                        seat == SeatState.MISSING -> MaterialTheme.colorScheme.onSurfaceVariant
                        seat == SeatState.LATE -> MaterialTheme.colorScheme.onSurfaceVariant
                        flagged -> accents.onErrorFill.copy(alpha = 0.8f)
                        else -> accents.onSuccessFill.copy(alpha = 0.8f)
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun StudentRow(
    student: Student,
    present: Int,
    sessions: Int,
    mark: Attendance?,
    onClick: () -> Unit,
    onToggle: ((Boolean) -> Unit)?,
    trend: StudentTrend? = null,
) {
    val noPhone = stringResource(R.string.roll_no_phone)
    val accents = LocalPingAccents.current
    PingCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = student.name, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    student.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(student.roll)
                        if (sessions > 0) append(" · ").append(present * 100 / sessions).append('%')
                        if (student.device.isEmpty()) append(" · ").append(noPhone)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!mark?.flag.isNullOrBlank()) {
                    Text(
                        flagText(mark!!.flag),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mark.flagged) accents.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (trend != null && trend.sessions > 1) {
                    Text(
                        stringResource(R.string.roll_trend_student, trend.present, trend.sessions),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onToggle != null) Checkbox(checked = mark != null, onCheckedChange = onToggle)
        }
    }
}

/** One bar per session, oldest on the left; the bar's colour is the same rate colour as the ring. */
@Composable
internal fun TrendBars(
    trend: AttendanceTrend,
    modifier: Modifier = Modifier,
) {
    val accents = LocalPingAccents.current
    val percentages = trend.points.joinToString(", ") { (it.rate * 100).roundToInt().toString() }
    val description = stringResource(R.string.roll_trend_chart, percentages)
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        trend.points.forEach { point ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(point.rate.coerceAtLeast(0.08f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(rateColor(point.rate, accents)),
            )
        }
    }
}

/** Big ring with "present / total" in the middle; the arc grows as students arrive. */
@Composable
internal fun ProgressRing(
    present: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val fraction = if (total == 0) 0f else present.toFloat() / total
    val sweep by animateFloatAsState(fraction, animationSpec = tween(600), label = "ring")
    val track = MaterialTheme.colorScheme.outlineVariant
    val accents = LocalPingAccents.current
    val arc = rateColor(fraction, accents)
    Box(
        modifier =
            modifier.semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(present.toFloat(), 0f..maxOf(total, 1).toFloat())
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2
            val box = Size(size.width - stroke, size.height - stroke)
            drawArc(track, -90f, 360f, false, Offset(inset, inset), box, style = Stroke(stroke))
            drawArc(
                arc,
                -90f,
                360f * sweep,
                false,
                Offset(inset, inset),
                box,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$present", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
            Text(
                stringResource(R.string.roll_of_total, total),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun LiveBadge() {
    val accents = LocalPingAccents.current
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pulse",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .alpha(pulse)
                .clip(CircleShape)
                .background(accents.error),
        )
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.roll_live), style = MaterialTheme.typography.labelMedium, color = accents.error)
    }
}

internal val Attendance.flagged get() = flag == Attendance.FLAG_OTHER_PHONE || flag == RollCallProtocol.FLAG_NEW_ROLL

/** Flags stay English in the database and CSV export; only the shown text is translated. */
@Composable
internal fun flagText(flag: String) =
    when (flag) {
        Attendance.FLAG_MANUAL -> stringResource(R.string.roll_flag_manual)
        Attendance.FLAG_LATE -> stringResource(R.string.roll_flag_late)
        Attendance.FLAG_OTHER_PHONE -> stringResource(R.string.roll_flag_other_phone)
        RollCallProtocol.FLAG_NEW_ROLL -> stringResource(R.string.roll_flag_new_roll)
        else -> flag
    }

/** Red under half, amber under three quarters, green above. */
internal fun rateColor(
    fraction: Float,
    accents: PingAccents,
): Color =
    when {
        fraction < 0.5f -> accents.error
        fraction < 0.75f -> accents.warning
        else -> accents.success
    }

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

@Composable
internal fun StudentPane(viewModel: RollCallViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var roll by remember { mutableStateOf(viewModel.roll) }
    var name by remember { mutableStateOf(viewModel.name) }
    var lastJoined by rememberSaveable { mutableStateOf<String?>(null) }
    val checking = state as? RollCallState.CheckingIn
    LaunchedEffect(checking?.joined) { checking?.joined?.let { lastJoined = it.label } }
    val context = LocalContext.current
    LaunchedEffect(checking?.confirmed) { if (checking?.confirmed == true) runCatching { context.vibrateDouble() } }
    val polite = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    val indicator =
        when {
            checking?.confirmed == true -> ConnectionState.PAIRED
            checking?.joined != null -> ConnectionState.CONNECTING
            checking != null -> ConnectionState.SCANNING
            else -> ConnectionState.IDLE
        }
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        ConnectionStatusIndicator(state = indicator, size = 96)
    }

    if (checking?.confirmed == true) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = polite.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Check, contentDescription = null, tint = LocalPingAccents.current.success)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.roll_confirmed, checking.joined?.label.orEmpty()),
                style = MaterialTheme.typography.titleLarge,
                color = LocalPingAccents.current.success,
            )
        }
        Button(
            onClick = viewModel::stop,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.action_done)) }
        return
    }

    PingCard {
        Text(stringResource(R.string.roll_student_intro), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = roll,
            onValueChange = {
                roll = it.take(RollCallProtocol.MAX_ROLL)
                viewModel.roll = roll
            },
            label = { Text(stringResource(R.string.roll_number)) },
            singleLine = true,
            enabled = checking?.joined == null,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it.take(RollCallProtocol.MAX_NAME)
                viewModel.name = name
            },
            label = { Text(stringResource(R.string.contact_label_name)) },
            singleLine = true,
            enabled = checking?.joined == null,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    val ready = RollCallProtocol.cleanRoll(roll).isNotEmpty()
    when {
        checking?.joined != null -> {
            Text(
                stringResource(R.string.roll_checked_in, checking.joined.label),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = polite.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.roll_stay_hint),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        checking != null -> {
            if (checking.found.isEmpty()) {
                Text(
                    stringResource(R.string.roll_searching),
                    textAlign = TextAlign.Center,
                    modifier = polite.fillMaxWidth(),
                )
            }
            checking.found.forEach { ad ->
                Button(onClick = { viewModel.join(ad) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.roll_join, ad.label))
                }
            }
        }
        else -> {
            lastJoined?.let {
                Text(
                    stringResource(R.string.roll_last_done, it),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = viewModel::startCheckingIn,
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(stringResource(R.string.roll_find))
            }
        }
    }
}
