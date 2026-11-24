package com.ping.app.ui.profile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.data.Identity
import com.ping.app.data.IdentityBook

/**
 * The saved self-cards: one chip per card, the active one selected, plus add, rename and a delete
 * that never removes the last card. Selecting a card is what a swap then sends.
 */
@Composable
fun IdentitySwitcher(
    book: IdentityBook,
    onSelect: (String) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (Identity, String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var adding by remember { mutableStateOf(false) }
    var renamingId by remember { mutableStateOf<String?>(null) }
    var deletingId by remember { mutableStateOf<String?>(null) }
    val active = book.active

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                book.identities.forEachIndexed { index, card ->
                    FilterChip(
                        selected = card.id == active?.id,
                        onClick = { onSelect(card.id) },
                        label = {
                            Text(card.label.ifBlank { stringResource(R.string.identity_unnamed, index + 1) })
                        },
                    )
                }
                AssistChip(
                    onClick = { adding = true },
                    label = { Text(stringResource(R.string.identity_add)) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                )
            }
            IconButton(onClick = { renamingId = active?.id }, enabled = active != null) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.identity_rename))
            }
            IconButton(
                onClick = { deletingId = active?.id },
                enabled = active != null && book.identities.size > 1,
            ) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.identity_delete))
            }
        }
        if (active != null && active.hasNoFields()) {
            Text(
                text = stringResource(R.string.identity_empty_card),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (adding) {
        LabelDialog(
            title = R.string.identity_add_title,
            initial = "",
            onConfirm = {
                onAdd(it)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }

    val renaming = book.identities.firstOrNull { it.id == renamingId }
    if (renaming != null) {
        LabelDialog(
            title = R.string.identity_rename_title,
            initial = renaming.label,
            onConfirm = {
                onRename(renaming, it)
                renamingId = null
            },
            onDismiss = { renamingId = null },
        )
    }

    val deleting = book.identities.firstOrNull { it.id == deletingId }
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text(stringResource(R.string.identity_delete_title)) },
            text = { Text(stringResource(R.string.identity_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(deleting.id)
                        deletingId = null
                    },
                ) {
                    Text(stringResource(R.string.identity_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun LabelDialog(
    title: Int,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val label = text.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.identity_label_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(label) }, enabled = label.isNotEmpty()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun Identity.hasNoFields(): Boolean =
    displayName.isBlank() && phone.isBlank() && email.isBlank() && social.isBlank() && note.isBlank()
