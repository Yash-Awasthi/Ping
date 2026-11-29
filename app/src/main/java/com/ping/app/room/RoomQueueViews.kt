package com.ping.app.room

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.room.RoomProtocol.RoomFile
import com.ping.app.ui.components.PingCard

/**
 * The whole queue above the file rows: one bar for every byte, the counts by state, the next file
 * that would start, and the single "download all" button. Hidden for a room with one file, whose
 * row already says everything. The per-file bars stay on the rows.
 */
@Composable
fun RoomQueueSummary(
    state: RoomState,
    files: List<RoomFile>,
    onDownloadAll: () -> Unit,
) {
    if (files.size <= 1) return
    val queue = RoomQueue.of(files, state.transfers)
    val percent = queue.percent
    val summary = pluralStringResource(R.plurals.room_queue_summary, queue.total, queue.done, queue.total, percent)
    val nextName = queue.next?.let { queueName(it) }
    val counts =
        stringResource(
            R.string.room_queue_counts,
            queue.queued,
            queue.receiving,
            queue.failed,
            queue.notStarted,
        )
    val spokenBase =
        pluralStringResource(
            R.plurals.room_queue_spoken,
            queue.total,
            queue.done,
            queue.total,
            percent,
            queue.queued,
            queue.receiving,
            queue.failed,
            queue.notStarted,
        )
    val spoken =
        if (nextName == null) {
            spokenBase
        } else {
            spokenBase + " " + stringResource(R.string.room_queue_spoken_next, nextName)
        }
    PingCard(modifier = Modifier.padding(vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = spoken },
            ) {
                Text(summary, style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                if (nextName != null) {
                    Text(
                        stringResource(R.string.room_queue_next, nextName),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    counts,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (queue.fetchable > 0) {
                Button(onClick = onDownloadAll, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.room_download_all, queue.fetchable))
                }
            }
        }
    }
}

private fun queueName(file: RoomFile) = if (file.path.isEmpty()) file.name else file.path + "/" + file.name
