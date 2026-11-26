// SPDX-License-Identifier: MIT
package com.ping.app.ui.exchange

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ping.app.R

/**
 * The accessible fallback. It says in words that it is weaker than a hand pose, and it shows only
 * the holds the engine published, so the screen cannot claim a confirmation pairing never got.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HoldConfirmPanel(
    thisPhone: Boolean,
    otherPhone: Boolean,
    onHold: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.exchange_hold_weaker),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.error,
        )
        if (thisPhone || otherPhone) {
            Text(
                text =
                    stringResource(
                        when {
                            thisPhone && otherPhone -> R.string.exchange_hold_both
                            thisPhone -> R.string.exchange_hold_other_waiting
                            else -> R.string.exchange_hold_one_side
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            text = stringResource(if (thisPhone) R.string.exchange_hold_confirmed else R.string.exchange_hold_action),
            modifier =
                Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .combinedClickable(onClick = {}, onLongClick = onHold)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}
