// SPDX-License-Identifier: MIT
package com.ping.app.room

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.ui.components.Avatar
import com.ping.app.ui.components.PingCard

/**
 * One row per peer, each with its own bar for the bytes this phone has moved for it. Shown once
 * there are two peers to compare, so a three-plus room scans without opening a file. Guests still
 * at the door keep their approval rows above and are left out here.
 */
@Composable
fun RoomPeerRows(
    state: RoomState,
    modifier: Modifier = Modifier,
) {
    val peers = remember(state) { RoomPeers.of(state) }.filter { it.state != RoomPeer.State.WAITING }
    if (peers.size < 2) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        peers.forEach { RoomPeerRow(it) }
    }
}

@Composable
private fun RoomPeerRow(peer: RoomPeer) {
    val label = peerLabel(peer)
    val percent = stringResource(R.string.room_relay_percent, peer.percent)
    val spoken =
        listOf(peer.name, label, if (peer.total > 0) percent else "")
            .filter { it.isNotEmpty() }
            .joinToString(", ")
    PingCard(
        modifier =
            Modifier
                .padding(vertical = 2.dp)
                .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Avatar(peer.name, size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        peer.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (label.isNotEmpty()) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (peer.total > 0) {
                    LinearProgressIndicator(
                        progress = { peer.percent / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        percent,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun peerLabel(peer: RoomPeer): String =
    when (peer.state) {
        RoomPeer.State.WAITING -> stringResource(R.string.room_wants_in, peer.name)
        RoomPeer.State.IN_ROOM -> ""
        RoomPeer.State.SENDING -> stringResource(R.string.room_sending)
        RoomPeer.State.RECEIVING -> stringResource(R.string.room_receiving)
        RoomPeer.State.RELAYING -> stringResource(R.string.room_relay)
        RoomPeer.State.DONE -> stringResource(R.string.room_relay_done)
        RoomPeer.State.FAILED -> stringResource(R.string.room_relay_failed)
    }
