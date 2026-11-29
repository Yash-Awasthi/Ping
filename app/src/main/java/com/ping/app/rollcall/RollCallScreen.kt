// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ping.app.R
import com.ping.app.service.NearbyExchangeService
import com.ping.app.ui.adaptiveMaxWidth
import com.ping.app.ui.components.PermissionDeniedState
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.theme.BrandBrush
import com.ping.app.ui.theme.LocalPingAccents
import com.ping.app.utils.RequiredPermissions

/** Attendance by proximity: one phone takes the roll, every student's phone answers it. */
@Composable
fun RollCallScreen(
    onBack: () -> Unit,
    viewModel: RollCallViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val view = LocalView.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var permissions by remember { mutableStateOf(RequiredPermissions.missing(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var permissionDismissed by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissions = RequiredPermissions.missing(context)
            asked = true
        }

    LaunchedEffect(Unit) {
        // Both share one transport; a swap still running would fight the roll call for the radio.
        NearbyExchangeService.stop(context)
        if (permissions.isNotEmpty()) permissionLauncher.launch(permissions.toTypedArray())
    }
    // Scanning and advertising both stall once the screen sleeps. The radio itself stops in
    // the ViewModel, so rotating the phone does not end a roll call.
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = {
                viewModel.stop()
                tab = 0
            }, text = { Text(stringResource(R.string.roll_tab_take)) })
            Tab(selected = tab == 1, onClick = {
                viewModel.stop()
                tab = 1
            }, text = { Text(stringResource(R.string.roll_tab_check_in)) })
        }
        Column(
            modifier = Modifier.fillMaxSize().adaptiveMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (asked && permissions.isNotEmpty() && !permissionDismissed) {
                PermissionDeniedState(
                    title = stringResource(R.string.perm_rationale_title),
                    body = stringResource(R.string.perm_rationale_subtitle),
                    onOpenSettings = { context.startActivity(openAppSettings(context)) },
                    onNotNow = { permissionDismissed = true },
                )
            } else if (tab == 0) {
                AdminPane(viewModel, onBack)
            } else {
                StudentPane(viewModel)
            }
        }
    }
}

private enum class Filter { ALL, MISSING, PRESENT, FLAGGED }

@Composable
private fun ColumnScope.AdminPane(
    viewModel: RollCallViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val open by viewModel.openSession.collectAsStateWithLifecycle()
    val students by viewModel.students.collectAsStateWithLifecycle()
    val rates by viewModel.rates.collectAsStateWithLifecycle()
    val sessionCount by viewModel.sessionCount.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Student?>(null) }

    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        viewModel.imported.collect { n ->
            val text =
                if (n < 0) {
                    resources.getString(R.string.roll_import_failed)
                } else {
                    resources.getQuantityString(R.plurals.roll_imported, n, n)
                }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    editing?.let { st ->
        EditStudentDialog(
            student = st,
            present = rates[st.roll] ?: 0,
            sessions = sessionCount,
            onSave = {
                viewModel.renameStudent(st.roll, it)
                editing = null
            },
            onRemove = {
                viewModel.removeStudent(st.roll)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }

    if (open == null) {
        SetupPane(viewModel, students, rates, sessionCount, onEdit = { editing = it }, onBack = onBack)
    } else {
        SessionPane(viewModel, open!!, students, rates, sessionCount, onEdit = { editing = it })
    }
}

@Composable
private fun ColumnScope.SetupPane(
    viewModel: RollCallViewModel,
    students: List<Student>,
    rates: Map<String, Int>,
    sessionCount: Int,
    onEdit: (Student) -> Unit,
    onBack: () -> Unit,
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val trend by viewModel.classTrend.collectAsStateWithLifecycle()
    val studentTrends by viewModel.studentTrends.collectAsStateWithLifecycle()
    var label by rememberSaveable { mutableStateOf("") }
    var showRoster by rememberSaveable { mutableStateOf(false) }
    val accents = LocalPingAccents.current
    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::importRoster)
        }

    // Start card: the class name and one big button.
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(BrandBrush)
                .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.roll_admin_title),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
            Text(
                stringResource(R.string.roll_admin_intro),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(RollCallProtocol.MAX_NAME) },
                label = { Text(stringResource(R.string.roll_class_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { viewModel.startTaking(label) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.roll_start))
            }
        }
    }

    // Class list: import, count, and an optional editable list.
    PingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.roll_class_list), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(R.plurals.roll_students, students.size, students.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = {
                importer.launch(arrayOf("text/*", "application/csv", "text/csv", "text/comma-separated-values"))
            }) {
                Text(stringResource(R.string.roll_import), color = accents.accent)
            }
            if (students.isNotEmpty()) {
                TextButton(onClick = { showRoster = !showRoster }) {
                    Text(
                        stringResource(if (showRoster) R.string.roll_hide else R.string.roll_manage),
                        color = accents.accent,
                    )
                }
            }
        }
        Text(
            stringResource(R.string.roll_import_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (trend.points.size >= 2) {
        PingCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    val latest = trend.latest
                    Text(stringResource(R.string.roll_trend_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        latest?.let { stringResource(R.string.roll_trend_latest, it.present, it.total) }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    trend.changePoints?.let { change ->
                        val points = kotlin.math.abs(change)
                        Text(
                            if (points == 0) {
                                stringResource(R.string.roll_trend_level)
                            } else {
                                pluralStringResource(
                                    if (change > 0) R.plurals.roll_trend_up else R.plurals.roll_trend_down,
                                    points,
                                    points,
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color =
                                when {
                                    change > 0 -> accents.success
                                    change < 0 -> accents.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
                TrendBars(trend, Modifier.width(120.dp).height(48.dp))
            }
        }
    }

    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showRoster) {
            items(students, key = { "s-" + it.roll }) { st ->
                StudentRow(
                    st,
                    rates[st.roll] ?: 0,
                    sessionCount,
                    mark = null,
                    onClick = { onEdit(st) },
                    onToggle = null,
                    trend = studentTrends[st.roll],
                )
            }
        } else {
            if (sessions.isNotEmpty()) {
                item { Text(stringResource(R.string.roll_history), style = MaterialTheme.typography.titleSmall) }
            }
            items(sessions, key = { it.id }) { s ->
                val total = maxOf(students.size, s.present, 1)
                PingCard(modifier = Modifier.clickable { viewModel.openSession.value = s.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                DateUtils.getRelativeTimeSpanString(s.startedAt).toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            stringResource(R.string.roll_fraction, s.present, total),
                            style = MaterialTheme.typography.titleMedium,
                            color = accents.accent,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { s.present.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = rateColor(s.present.toFloat() / total, accents),
                    )
                }
            }
            item { TextButton(onClick = onBack) { Text(stringResource(R.string.action_close)) } }
        }
    }
}

@Composable
private fun ColumnScope.SessionPane(
    viewModel: RollCallViewModel,
    sessionId: String,
    students: List<Student>,
    rates: Map<String, Int>,
    sessionCount: Int,
    onEdit: (Student) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val attendance by viewModel.attendance.collectAsStateWithLifecycle()
    val studentTrends by viewModel.studentTrends.collectAsStateWithLifecycle()
    val plan by viewModel.seating.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSeating by rememberSaveable { mutableStateOf(false) }
    val accents = LocalPingAccents.current

    val live = (state as? RollCallState.Taking)?.sessionId == sessionId
    val title = (state as? RollCallState.Taking)?.label ?: sessions.firstOrNull { it.id == sessionId }?.label.orEmpty()
    val marks = attendance.associateBy { it.roll }
    val listed = students.mapTo(HashSet()) { it.roll }
    val unlisted = attendance.filter { it.roll !in listed }.map { Student(it.roll, it.roll, "") }
    val roster = students + unlisted
    val present = roster.count { it.roll in marks }
    val flagged = attendance.count { it.flagged }
    val total = roster.size
    val resources = LocalResources.current
    val pdfLabels =
        RollCallPdf.Labels(
            roll = stringResource(R.string.roll_export_col_roll),
            name = stringResource(R.string.roll_export_col_name),
            status = stringResource(R.string.roll_export_col_status),
            page = stringResource(R.string.roll_export_page),
            empty = stringResource(R.string.roll_export_empty),
        )
    // The system picker grants write access to the chosen file, so no FileProvider or permission.
    val csvWriter =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(RollCallExport.CSV_MIME)) { uri ->
            uri?.let(viewModel::exportCsv)
        }
    val pdfWriter =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(RollCallExport.PDF_MIME)) { uri ->
            uri?.let { viewModel.exportPdf(it, title, pdfLabels) }
        }
    LaunchedEffect(Unit) {
        viewModel.exported.collect { ok ->
            val text = if (ok) R.string.roll_export_saved else R.string.roll_export_failed
            Toast.makeText(context, resources.getString(text), Toast.LENGTH_SHORT).show()
        }
    }
    // Header: progress ring, title, live dot and the three counts.
    PingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(present, total, modifier = Modifier.size(104.dp))
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (live) LiveBadge()
                Text(
                    listOf(
                        pluralStringResource(R.plurals.roll_count_present, present, present),
                        pluralStringResource(R.plurals.roll_count_missing, total - present, total - present),
                        pluralStringResource(R.plurals.roll_count_flagged, flagged, flagged),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (live) {
                Button(onClick = viewModel::stop) { Text(stringResource(R.string.roll_stop)) }
            } else {
                Button(onClick = { viewModel.openSession.value = null }) { Text(stringResource(R.string.action_done)) }
                TextButton(onClick = viewModel::deleteOpenSession) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { csvWriter.launch(RollCallExport.fileName(title, "csv")) }) {
                Text(stringResource(R.string.roll_export))
            }
            OutlinedButton(onClick = { pdfWriter.launch(RollCallExport.fileName(title, "pdf")) }) {
                Text(stringResource(R.string.roll_export_pdf))
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Filter.values().forEach { f ->
            FilterChip(
                selected = filter == f,
                onClick = { filter = f },
                label = {
                    Text(
                        stringResource(
                            when (f) {
                                Filter.ALL -> R.string.roll_filter_all
                                Filter.MISSING -> R.string.roll_filter_missing
                                Filter.PRESENT -> R.string.roll_filter_present
                                Filter.FLAGGED -> R.string.roll_filter_flagged
                            },
                        ),
                    )
                },
            )
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { grid = !grid }) {
            Text(stringResource(if (grid) R.string.roll_view_list else R.string.roll_view_grid), color = accents.accent)
        }
    }

    if (!grid) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.roll_search)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Missing students first while the roll fills in, so the gaps stay on top. A seating plan
    // replaces that with the room's own order, placed seats first and everyone else by roll.
    val ordered =
        plan?.order(roster)
            ?: roster.sortedWith(compareBy<Student> { live && it.roll in marks }.thenBy { it.roll })
    val shown =
        ordered
            .filter { st ->
                val m = marks[st.roll]
                when (filter) {
                    Filter.ALL -> true
                    Filter.MISSING -> m == null
                    Filter.PRESENT -> m != null
                    Filter.FLAGGED -> m?.flagged == true
                }
            }.filter { query.isBlank() || grid || it.roll.contains(query, true) || it.name.contains(query, true) }

    // An unlisted roll has no student row yet, so there is nothing to edit.
    val edit = { st: Student -> if (st.roll in listed) onEdit(st) }
    if (roster.isEmpty()) {
        Text(
            stringResource(R.string.roll_empty_roster),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
        )
    } else if (grid) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.roll_grid_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { showSeating = true }) {
                Text(stringResource(R.string.seating_import), color = accents.accent)
            }
        }
        Text(
            stringResource(R.string.roll_grid_cycle_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        plan?.let { p ->
            Text(
                stringResource(R.string.seating_active, p.rows, p.columns, p.placed),
                style = MaterialTheme.typography.bodySmall,
                color = accents.accent,
            )
        }
        LazyVerticalGrid(
            columns = plan?.let { GridCells.Fixed(it.columns.coerceAtLeast(1)) } ?: GridCells.Adaptive(64.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.roll }) { st ->
                val m = marks[st.roll]
                SeatTile(
                    student = st,
                    mark = m,
                    onToggle = { viewModel.setSeat(st.roll, SeatState.of(m).next()) },
                    onLongPress = { edit(st) },
                )
            }
        }
    } else {
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.roll }) { st ->
                val m = marks[st.roll]
                StudentRow(
                    st,
                    rates[st.roll] ?: 0,
                    sessionCount,
                    mark = m,
                    onClick = { edit(st) },
                    onToggle = { viewModel.setPresent(st.roll, it) },
                    trend = studentTrends[st.roll],
                )
            }
        }
    }

    if (showSeating) {
        SeatingImportDialog(
            current = plan,
            onApply = {
                viewModel.applySeating(it)
                showSeating = false
            },
            onClear = {
                viewModel.clearSeating()
                showSeating = false
            },
            onDismiss = { showSeating = false },
        )
    }
}

private fun openAppSettings(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
