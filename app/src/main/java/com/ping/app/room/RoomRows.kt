// SPDX-License-Identifier: MIT
package com.ping.app.room

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.room.RoomProtocol.Note
import com.ping.app.ui.components.PingCard

@Composable
internal fun RelayRow(
    state: RoomState,
    gid: String,
    transfer: Transfer,
) {
    val context = LocalContext.current
    val file = state.manifest.files.firstOrNull { it.id == gid }
    val name = file?.let { shownName(it.path, it.name) } ?: gid
    PingCard(modifier = Modifier.padding(vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(
                    R.string.room_relay_leg,
                    name,
                    transfer.relayFrom ?: "?",
                    transfer.relayTo ?: "?",
                ),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                transfer.status == Transfer.Status.RECEIVING && transfer.total > 0 -> {
                    LinearProgressIndicator(
                        progress = { transfer.bytes.toFloat() / transfer.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    val percent = (transfer.bytes * 100 / transfer.total).toInt()
                    Text(
                        text =
                            transferRate(transfer)?.let { (perSecond, secondsLeft) ->
                                stringResource(
                                    R.string.room_relay_progress,
                                    percent,
                                    Formatter.formatShortFileSize(context, perSecond),
                                    DateUtils.formatElapsedTime(secondsLeft),
                                )
                            } ?: stringResource(R.string.room_relay_percent, percent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                transfer.status == Transfer.Status.DONE ->
                    Text(
                        stringResource(R.string.room_relay_done),
                        style = MaterialTheme.typography.bodySmall,
                    )
                transfer.status == Transfer.Status.FAILED ->
                    Text(
                        stringResource(R.string.room_relay_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                else -> Text(stringResource(R.string.room_receiving), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun NoteRow(note: Note) {
    val context = LocalContext.current
    val copy = stringResource(R.string.action_copy)
    PingCard(modifier = Modifier.padding(vertical = 4.dp)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = copy) {
                        clipboard(context).setPrimaryClip(ClipData.newPlainText(note.from, note.text))
                        Toast.makeText(context, R.string.contact_copied, Toast.LENGTH_SHORT).show()
                    }.padding(vertical = 6.dp),
        ) {
            Text(
                note.from,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(note.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun clipboard(context: Context) = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
