package com.ping.app.ui.practice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ping.app.R
import com.ping.app.auth.CustomGesture
import com.ping.app.auth.GestureCamera
import com.ping.app.auth.GestureFingerprint
import com.ping.app.auth.GestureLibrary
import com.ping.app.ui.components.GestureGuideButton
import com.ping.app.ui.components.GesturePreview
import com.ping.app.ui.components.PermissionDeniedState
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.components.SectionLabel
import com.ping.app.ui.theme.LocalPingAccents
import com.ping.app.utils.RequiredPermissions
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import javax.inject.Inject

/** App-private file the drill persists to; the store caps and repairs it itself. */
private const val PRACTICE_ATTEMPTS_FILE = "practice_attempts.json"

@HiltViewModel
class PracticeViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val camera: GestureCamera,
    ) : ViewModel() {
        val state = camera.state
        val surfaceRequest = camera.surfaceRequest
        val metrics = MutableStateFlow("")
        val saved = MutableStateFlow(CustomGesture.load(context))

        /** Where attempts survive a restart; JSON in app-private storage, written off the main thread. */
        private val store: DrillStore = JsonDrillStore(File(context.filesDir, PRACTICE_ATTEMPTS_FILE))
        private val drill = PracticeDrill()

        /** Every recorded practice attempt; the screen derives the confusion matrix from this list. */
        val attempts = MutableStateFlow<List<PracticeAttempt>>(emptyList())
        val drillTarget = MutableStateFlow<DrillTarget?>(null)
        val drillRunning = MutableStateFlow(false)
        val drillCount = MutableStateFlow(0)

        /** Hold progress for the live pose; a new phase per analysis frame, so only its line reads it. */
        val hold = MutableStateFlow<HoldSteady.Phase>(HoldSteady.Phase.NoPose)
        private val holdSteady = HoldSteady()

        init {
            viewModelScope.launch {
                attempts.value = (store.load() + attempts.value).takeLast(JsonDrillStore.MAX_ATTEMPTS)
            }
            // A frame without a hand never reaches onLandmarks, so the state clears the hold instead.
            viewModelScope.launch {
                camera.state.collect { if (it.poseCode() == null) hold.value = holdSteady.reset() }
            }
            camera.onLandmarks = { pts ->
                val flat = FloatArray(pts.size * 3)
                pts.forEachIndexed { i, p ->
                    flat[i * 3] = p.first
                    flat[i * 3 + 1] = p.second
                    flat[i * 3 + 2] = p.third
                }
                metrics.value =
                    com.ping.app.auth.GestureFingerprint
                        .metrics(flat)
                // One tick per analysed frame; the state still describes the pose from a frame ago.
                hold.value = holdSteady.onFrame(camera.state.value.poseCode())
            }
        }

        /** Saving under an existing name replaces that gesture. */
        fun save(gesture: CustomGesture) = update(saved.value.filter { it.name != gesture.name } + gesture)

        fun delete(gesture: CustomGesture) = update(saved.value - gesture)

        private fun update(gestures: List<CustomGesture>) {
            saved.value = gestures
            CustomGesture.save(context, gestures)
        }

        /** Cycles shared poses then saved gestures; the first tap picks the first pose. */
        fun nextDrillTarget() {
            if (drillRunning.value) return
            val targets =
                GestureLibrary.poses.map { DrillTarget(it.id, context.getString(it.name)) } +
                    saved.value.map { DrillTarget(CUSTOM_TARGET_PREFIX + it.name, it.name, it.steps) }
            if (targets.isEmpty()) return
            val index = targets.indexOfFirst { it.id == drill.target?.id }
            val next = targets[(index + 1) % targets.size]
            drill.choose(next)
            drillTarget.value = next
            drillCount.value = 0
        }

        fun toggleDrill() {
            if (drillRunning.value) {
                stopDrill()
            } else if (drill.start()) {
                drillRunning.value = true
                drillCount.value = 0
            }
        }

        fun stopDrill() {
            drill.stop()
            drillRunning.value = false
        }

        /** Called once per locked pose, keyed on the fingerprint code; records at most one attempt. */
        fun onPracticeLocked(fingerprint: GestureFingerprint) {
            val attempt = drill.onLocked(fingerprint.code, fingerprint.label(context.resources)) ?: return
            attempts.value = (attempts.value + attempt).takeLast(JsonDrillStore.MAX_ATTEMPTS)
            drillCount.value = drill.recorded
            viewModelScope.launch { store.save(attempts.value) }
        }

        override fun onCleared() {
            camera.onLandmarks = null
        }

        fun start(owner: LifecycleOwner) = camera.start(owner)

        fun stop() = camera.stop()
    }

/** Metrics change every frame, so only this line reads them. */
@Composable
private fun LiveMetrics(
    fingerprint: GestureFingerprint?,
    metricsFlow: StateFlow<String>,
) {
    val metrics by metricsFlow.collectAsStateWithLifecycle()
    Text(
        text =
            listOf(
                fingerprint?.code.orEmpty(),
                fingerprint?.let { "open ${it.openFingers} · closed ${it.closedFingers}" }.orEmpty(),
                metrics,
            ).filter { it.isNotEmpty() }.joinToString(" · "),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** At most this many gestures in the grid, most-attempted first, so it fits a phone screen. */
private const val MATRIX_GESTURES = 8

/** An off-diagonal count at or above this is tinted as a warning; the number is always shown too. */
private const val MATRIX_WARNING_COUNT = 3

/**
 * A compact expected-by-actual grid. Counts carry the meaning; colour only adds emphasis:
 * the diagonal is success green and heavy confusions use the warning amber.
 */
@Composable
private fun ConfusionMatrixCard(
    matrix: ConfusionMatrix,
    names: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val accents = LocalPingAccents.current
    PingCard(modifier) {
        SectionLabel(stringResource(R.string.practice_confusion_title))
        if (matrix.isEmpty) {
            Text(
                text = stringResource(R.string.practice_confusion_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@PingCard
        }

        val gestures = matrix.gestures.take(MATRIX_GESTURES)
        val pairs = matrix.worstPairs(Int.MAX_VALUE)

        fun name(id: String): String =
            names[id] ?: GestureLibrary.poses.firstOrNull { it.id == id }?.let { resources.getString(it.name) } ?: id

        val top = pairs.firstOrNull()
        if (top == null) {
            Text(
                text = stringResource(R.string.practice_confusion_none),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            val attempts = matrix.perGesture.firstOrNull { it.gesture == top.expected }?.attempts ?: 0
            Text(
                text =
                    stringResource(
                        R.string.practice_confusion_top,
                        name(top.expected),
                        name(top.actual),
                        top.count,
                        attempts,
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        val columns = gestures.mapIndexed { index, id -> "${index + 1} ${name(id)}" }.joinToString(", ")
        Text(
            text = stringResource(R.string.practice_confusion_columns, columns),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.weight(1.6f))
                gestures.forEachIndexed { index, _ ->
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            gestures.forEach { expected ->
                val score = matrix.perGesture.firstOrNull { it.gesture == expected }
                val rowTop = pairs.firstOrNull { it.expected == expected }
                val spoken =
                    if (score != null && rowTop != null) {
                        stringResource(
                            R.string.practice_confusion_row,
                            name(expected),
                            score.passes,
                            score.attempts,
                            name(rowTop.actual),
                            rowTop.count,
                        )
                    } else {
                        stringResource(
                            R.string.practice_confusion_row_clear,
                            name(expected),
                            score?.passes ?: 0,
                            score?.attempts ?: 0,
                        )
                    }
                Row(
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = name(expected),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.6f),
                    )
                    gestures.forEach { actual ->
                        val count = matrix.count(expected, actual)
                        val color =
                            when {
                                expected == actual && count > 0 -> accents.success
                                expected != actual && count >= MATRIX_WARNING_COUNT -> accents.warning
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.practice_confusion_legend),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Shows what Ping sees your hand doing, live, and never connects to anything. Use it to learn a
 * gesture before agreeing on it with someone, or to record one of your own.
 */
@Composable
fun PracticeScreen(
    onBack: () -> Unit,
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val owner = context as? LifecycleOwner
    val state = viewModel.state.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val matrix =
        remember(attempts) {
            val known = attempts.flatMap { listOf(it.expected, it.actual) }.toSet()
            ConfusionMatrix.from(attempts, known)
        }
    val drillTarget by viewModel.drillTarget.collectAsStateWithLifecycle()
    val drillRunning by viewModel.drillRunning.collectAsStateWithLifecycle()
    val drillCount by viewModel.drillCount.collectAsStateWithLifecycle()
    val scoreRows = remember(attempts) { PracticeScore.rows(attempts) }
    val targetVerdict =
        remember(attempts, drillTarget) {
            drillTarget?.let { PracticeScore.verdictFor(attempts, it.id) }
        }

    val surfaceRequest by viewModel.surfaceRequest.collectAsStateWithLifecycle()

    var permissions by remember { mutableStateOf(RequiredPermissions.missing(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var permissionDismissed by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissions = RequiredPermissions.missing(context)
            asked = true
        }

    LaunchedEffect(Unit) {
        if (owner != null) viewModel.start(owner)
        if (permissions.isNotEmpty()) permissionLauncher.launch(permissions.toTypedArray())
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopDrill()
            viewModel.stop()
        }
    }

    // State changes every frame (stability ticks); the screen only needs to redraw when the pose does.
    val fingerprint by remember {
        derivedStateOf {
            when (val s = state.value) {
                is GestureCamera.State.Detecting -> s.fingerprint
                is GestureCamera.State.Locked -> s.fingerprint
                else -> null
            }
        }
    }
    val locked by remember { derivedStateOf { (state.value as? GestureCamera.State.Locked)?.fingerprint } }
    LaunchedEffect(fingerprint?.code) {
        fingerprint?.let { Timber.d("Practice %s | %s", it.label(resources), viewModel.metrics.value) }
    }
    // One launch per new locked code, never per frame; the drill itself refuses locks when stopped.
    LaunchedEffect(locked?.code, drillRunning) {
        val fp = locked ?: return@LaunchedEffect
        if (drillRunning) viewModel.onPracticeLocked(fp)
    }

    val names =
        remember(attempts) {
            buildMap {
                GestureLibrary.poses.forEach { put(it.id, resources.getString(it.name)) }
                attempts.forEach {
                    if (it.expectedLabel.isNotEmpty()) put(it.expected, it.expectedLabel)
                    if (it.actualLabel.isNotEmpty()) put(it.actual, it.actualLabel)
                }
            }
        }

    val steps = remember { mutableStateListOf<String>() }
    val labels = remember { mutableStateListOf<String>() }
    var name by remember { mutableStateOf("") }

    if (asked && permissions.isNotEmpty() && !permissionDismissed) {
        PermissionDeniedState(
            title = stringResource(R.string.perm_rationale_title),
            body = stringResource(R.string.perm_rationale_subtitle),
            onOpenSettings = { context.startActivity(openAppSettings(context)) },
            onNotNow = { permissionDismissed = true },
        )
        return
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.practice_title), style = MaterialTheme.typography.headlineSmall)
        PingCard {
            Text(
                text = fingerprint?.label(resources) ?: stringResource(R.string.gesture_no_hand),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            LiveMetrics(fingerprint, viewModel.metrics)
        }
        HoldSteadyLine(viewModel.hold)
        GesturePreview(surfaceRequest)
        GestureGuideButton()
        PracticeDrillCard(
            target = drillTarget?.label,
            running = drillRunning,
            recorded = drillCount,
            onNext = viewModel::nextDrillTarget,
            onToggle = viewModel::toggleDrill,
        )
        PracticeScoreCard(scoreRows, drillTarget?.label, targetVerdict, names)
        ConfusionMatrixCard(matrix, names)

        PingCard {
            SectionLabel(stringResource(R.string.custom_gestures_title))
            Text(
                stringResource(R.string.custom_gestures_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (steps.isNotEmpty()) Text(labels.joinToString("  →  "), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // A second step equal to the first could never be made live: the swap screen waits for a change.
                OutlinedButton(
                    enabled =
                        locked.let {
                            it != null &&
                                steps.size < CustomGesture.MAX_STEPS &&
                                steps.lastOrNull() != it.code
                        },
                    onClick = {
                        locked?.let {
                            steps += it.code
                            labels += it.label(resources)
                        }
                    },
                ) { Text(stringResource(R.string.custom_gesture_add_step)) }
                if (steps.isNotEmpty()) {
                    TextButton(onClick = {
                        steps.clear()
                        labels.clear()
                    }) { Text(stringResource(R.string.custom_gesture_clear)) }
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.custom_gesture_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = name.isNotBlank() && steps.isNotEmpty(),
                onClick = {
                    viewModel.save(CustomGesture(name.trim(), steps.toList(), labels.toList()))
                    steps.clear()
                    labels.clear()
                    name = ""
                },
            ) { Text(stringResource(R.string.action_save)) }
            saved.forEach { gesture ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(gesture.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            gesture.labels.joinToString("  →  "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { viewModel.delete(gesture) }) { Text(stringResource(R.string.action_delete)) }
                }
            }
        }
        OutlinedButton(onClick = onBack) { Text(stringResource(R.string.action_done)) }
    }
}

private fun openAppSettings(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }

/** The pose code on screen, or null when no hand is being tracked. */
private fun GestureCamera.State.poseCode(): String? =
    when (this) {
        is GestureCamera.State.Detecting -> fingerprint.code
        is GestureCamera.State.Locked -> fingerprint.code
        else -> null
    }
