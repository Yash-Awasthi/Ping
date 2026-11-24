// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RollCallViewModel
    @Inject
    constructor(
        private val rollCall: RollCall,
        private val dao: RollCallDao,
        @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    ) : ViewModel() {

        /** roll to sessions present, for each student's attendance rate. */
        val rates: StateFlow<Map<String, Int>> =
            dao
                .observeRates()
                .map { list -> list.associate { it.roll to it.present } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

        val sessionCount: StateFlow<Int> =
            dao.observeSessionCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

        private val _imported = MutableSharedFlow<Int>(extraBufferCapacity = 1)

        /** Rows read from the last class-list import; -1 when the file could not be read. */
        val imported: SharedFlow<Int> = _imported

        fun importRoster(uri: Uri) {
            viewModelScope.launch(Dispatchers.IO) {
                val n =
                    runCatching {
                        val text =
                            appContext.contentResolver.openInputStream(uri)!!.use { input ->
                                val bytes = input.readNBytesCapped(MAX_ROSTER_BYTES + 1)
                                require(bytes.size <= MAX_ROSTER_BYTES) { "class list too large" }
                                bytes.toString(Charsets.UTF_8)
                            }
                        rollCall.importRoster(text)
                    }.getOrDefault(-1)
                _imported.tryEmit(n)
            }
        }

        fun renameStudent(
            roll: String,
            name: String,
        ) {
            viewModelScope.launch { rollCall.renameStudent(roll, name) }
        }

        fun removeStudent(roll: String) {
            viewModelScope.launch { rollCall.removeStudent(roll) }
        }

        val state = rollCall.state

        val students: StateFlow<List<Student>> =
            dao.observeStudents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val sessions: StateFlow<List<SessionSummary>> =
            dao.observeSessions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        /** The class's attendance over the recent sessions, oldest first. */
        val classTrend: StateFlow<AttendanceTrend> =
            combine(dao.observeSessions(), dao.observeStudents()) { sessions, students ->
                RollCallTrend.forClass(sessions, students.size)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AttendanceTrend())

        /** Each student's answered-session count over the same window. */
        val studentTrends: StateFlow<Map<String, StudentTrend>> =
            combine(dao.observeSessions(), dao.observeAllAttendance()) { sessions, marks ->
                marks
                    .map { it.roll }
                    .toSet()
                    .mapNotNull { roll -> RollCallTrend.forStudent(roll, sessions, marks)?.let { roll to it } }
                    .toMap()
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

        private val seatingStore: SeatingStore = FileSeatingStore(File(appContext.filesDir, SEATING_FILE))

        private val _seating = MutableStateFlow<SeatingPlan?>(null)

        /** The room's plan for the grid; null until one is imported or after a clear. */
        val seating: StateFlow<SeatingPlan?> = _seating

        init {
            viewModelScope.launch(Dispatchers.IO) { _seating.value = seatingStore.load() }
        }

        /** Reorders the grid to the room and remembers the plan for the next session. */
        fun applySeating(plan: SeatingPlan) {
            _seating.value = plan
            viewModelScope.launch(Dispatchers.IO) { seatingStore.save(plan) }
        }

        fun clearSeating() {
            _seating.value = null
            viewModelScope.launch(Dispatchers.IO) { seatingStore.save(null) }
        }

        /** The session the admin is looking at: the live one, or one opened from history. */
        val openSession = MutableStateFlow<String?>(null)

        val attendance: StateFlow<List<Attendance>> =
            openSession
                .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeAttendance(id) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        var roll: String
            get() = rollCall.savedRoll
            set(v) {
                rollCall.savedRoll = v
            }

        var name: String
            get() = rollCall.savedName
            set(v) {
                rollCall.savedName = v
            }

        fun startTaking(label: String) {
            rollCall.startTaking(label)
            openSession.value = (rollCall.state.value as? RollCallState.Taking)?.sessionId
        }

        fun stop() = rollCall.stop()

        override fun onCleared() = rollCall.stop()

        fun startCheckingIn() = rollCall.startCheckingIn()

        fun join(ad: RollCallProtocol.AdminAdvert) = rollCall.join(ad)

        fun setPresent(
            roll: String,
            present: Boolean,
        ) {
            openSession.value?.let { rollCall.setPresent(it, roll, present) }
        }

        /** The grid cycles missing -> present -> late -> missing; the list keeps its checkbox. */
        fun setSeat(
            roll: String,
            seat: SeatState,
        ) {
            openSession.value?.let { rollCall.setSeat(it, roll, seat) }
        }

        fun deleteOpenSession() {
            val id = openSession.value ?: return
            openSession.value = null
            viewModelScope.launch { rollCall.deleteSession(id) }
        }

        private val _exported = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

        /** True when the last export wrote its file, false when the picked destination failed. */
        val exported: SharedFlow<Boolean> = _exported

        fun exportCsv(uri: Uri) =
            export(uri) { id ->
                RollCallExport.csv(students.value, dao.attendance(id)).toByteArray(Charsets.UTF_8)
            }

        fun exportPdf(
            uri: Uri,
            label: String,
            labels: RollCallPdf.Labels,
        ) = export(uri) { id ->
            val startedAt = dao.session(id)?.startedAt ?: System.currentTimeMillis()
            val sheet = RollCallExport.sheet(label, startedAt, students.value, dao.attendance(id))
            RollCallPdf.render(sheet, labels)
        }

        /** Builds the file off the main thread and writes it to the picker's URI; never throws out. */
        private fun export(
            uri: Uri,
            body: suspend (String) -> ByteArray,
        ) {
            val id = openSession.value
            if (id == null) {
                _exported.tryEmit(false)
                return
            }
            viewModelScope.launch(Dispatchers.IO) {
                val ok =
                    runCatching {
                        val bytes = body(id)
                        appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("no output stream for $uri")
                    }.isSuccess
                _exported.tryEmit(ok)
            }
        }
    }

private const val SEATING_FILE = "seating.json"

private const val MAX_ROSTER_BYTES = 1024 * 1024

private fun java.io.InputStream.readNBytesCapped(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
