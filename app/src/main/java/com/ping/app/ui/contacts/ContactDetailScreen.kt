package com.ping.app.ui.contacts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ping.app.R
import com.ping.app.data.ContactField
import com.ping.app.data.ContactLabel
import com.ping.app.data.ContactNote
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import com.ping.app.ui.components.Avatar
import com.ping.app.ui.components.EmptyState
import com.ping.app.ui.components.ErrorState
import com.ping.app.ui.components.LoadingState
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.components.PingIconButton
import com.ping.app.ui.components.SectionLabel
import com.ping.app.ui.readyValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailScreen(
    contactId: String,
    onBack: () -> Unit,
    viewModel: ContactDetailViewModel =
        hiltViewModel<ContactDetailViewModel, ContactDetailViewModel.Factory> { it.create(contactId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    val contact = state.readyValue
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }

    when (val current = state) {
        is UiState.Loading -> LoadingState(stringResource(R.string.state_loading))
        is UiState.Failed -> ErrorState(stringResource(R.string.contact_load_failed))
        is UiState.Ready ->
            if (current.value == null) {
                EmptyState(
                    title = stringResource(R.string.contact_not_found_title),
                    body = stringResource(R.string.contact_not_found_body),
                    actionLabel = stringResource(R.string.action_back),
                    onAction = onBack,
                )
            }
    }

    contact?.let { c ->
        if (editing) {
            EditContactDialog(
                contact = c,
                onSave = {
                    viewModel.save(it)
                    editing = false
                },
                onDismiss = { editing = false },
            )
        }
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Text(c.displayName.ifBlank { stringResource(R.string.contact_unknown_name) })
                },
                navigationIcon = {
                    PingIconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    PingIconButton(onClick = { editing = true }) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                },
            )

            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp)
                        .testTag("contact-scroll")
                        .verticalScroll(rememberScrollState()),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Avatar(name = c.displayName, size = 88.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = c.displayName.ifBlank { stringResource(R.string.contact_unknown_name) },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text =
                            stringResource(
                                R.string.contact_swapped_on,
                                DateUtils.formatDateTime(
                                    context,
                                    c.receivedAt,
                                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or
                                        DateUtils.FORMAT_SHOW_TIME,
                                ),
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                val details =
                    buildList {
                        if (c.phone.isNotBlank()) add(stringResource(R.string.contact_label_phone) to c.phone)
                        if (c.email.isNotBlank()) add(stringResource(R.string.contact_label_email) to c.email)
                        if (c.social.isNotBlank()) add(stringResource(R.string.contact_label_social) to c.social)
                        if (c.note.isNotBlank()) add(stringResource(R.string.contact_label_note) to c.note)
                        if (c.memo.isNotBlank()) add(stringResource(R.string.contact_label_memo) to c.memo)
                    }
                PingCard {
                    details.forEachIndexed { i, (label, value) ->
                        if (i > 0) Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                LabelChips(labels = extras.labels, onToggle = viewModel::setLabel)

                Spacer(modifier = Modifier.height(20.dp))

                CustomFieldsSection(
                    fields = extras.fields,
                    onAdd = viewModel::setCustomField,
                    onRemove = viewModel::removeCustomField,
                )

                Spacer(modifier = Modifier.height(20.dp))

                NotesSection(
                    notes = extras.notes,
                    onAdd = viewModel::addNote,
                    onDelete = viewModel::deleteNote,
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Action buttons
                Row(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_DIAL, "tel:${c.phone}".toUri()))
                        },
                        enabled = c.phone.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null)
                        Text(" " + stringResource(R.string.action_call))
                    }
                    Spacer(modifier = Modifier.weight(0.1f))
                    Button(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:${c.email}".toUri()))
                        },
                        enabled = c.email.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Email, contentDescription = null)
                        Text(" " + stringResource(R.string.action_email_verb))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val text =
                                listOf(c.displayName, c.phone, c.email, c.social, c.note)
                                    .filter { it.isNotBlank() }
                                    .joinToString("\n")
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Contact", text))
                            Toast.makeText(context, R.string.contact_copied, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_copy))
                    }
                    Spacer(modifier = Modifier.weight(0.1f))
                    val starState = stringResource(if (c.isFavorite) R.string.favourite_on else R.string.favourite_off)
                    PingIconButton(
                        onClick = { viewModel.toggleFavorite(c) },
                        modifier = Modifier.semantics { stateDescription = starState },
                    ) {
                        Icon(
                            if (c.isFavorite) Icons.Default.Star else StarOutline,
                            contentDescription =
                                stringResource(
                                    if (c.isFavorite) R.string.favourite_remove else R.string.favourite_add,
                                ),
                            tint =
                                if (c.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val insert =
                                Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                    type = ContactsContract.RawContacts.CONTENT_TYPE
                                    putExtra(ContactsContract.Intents.Insert.NAME, c.displayName)
                                    putExtra(ContactsContract.Intents.Insert.PHONE, c.phone)
                                    putExtra(ContactsContract.Intents.Insert.EMAIL, c.email)
                                    putExtra(ContactsContract.Intents.Insert.NOTES, c.note)
                                }
                            runCatching { context.startActivity(insert) }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_add_to_phone))
                    }
                    Spacer(modifier = Modifier.weight(0.1f))
                    OutlinedButton(
                        onClick = {
                            val send =
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/x-vcard"
                                    putExtra(Intent.EXTRA_TEXT, c.toVCard())
                                }
                            runCatching { context.startActivity(Intent.createChooser(send, null)) }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_share_vcard))
                    }
                }
            }

            // Delete is destructive and one-handed: pinned below the scroll, so a long card cannot
            // put it past the fold.
            OutlinedButton(
                onClick = {
                    viewModel.deleteContact(c)
                    onBack()
                },
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp)
                        .testTag("contact-delete"),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Text(" " + stringResource(R.string.action_delete))
            }
        }
    }
}

// Material's star_border; the core icon set only ships the filled star.
private val StarOutline: ImageVector =
    ImageVector
        .Builder("StarOutline", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            addPathNodes(
                "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24z" +
                    "M12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z",
            ),
            fill = SolidColor(Color.Black),
        ).build()

/** Chips for the fixed label set; tapping one toggles it, and every chip is named for a screen reader. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelChips(
    labels: Set<ContactLabel>,
    onToggle: (ContactLabel, Boolean) -> Unit,
) {
    SectionLabel(stringResource(R.string.contact_card_labels))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ContactLabel.entries.forEach { label ->
            FilterChip(
                selected = label in labels,
                onClick = { onToggle(label, label !in labels) },
                label = { Text(stringResource(labelName(label))) },
            )
        }
    }
}

private fun labelName(label: ContactLabel): Int =
    when (label) {
        ContactLabel.WORK -> R.string.contact_label_work
        ContactLabel.PERSONAL -> R.string.contact_label_personal
        ContactLabel.FAMILY -> R.string.contact_label_family
    }

/** The owner's own label/value pairs, each removable, with two fields to add another. */
@Composable
private fun CustomFieldsSection(
    fields: List<ContactField>,
    onAdd: (String, String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    SectionLabel(stringResource(R.string.contact_card_fields))
    PingCard {
        fields.forEachIndexed { i, field ->
            if (i > 0) Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = field.name.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(text = field.value, style = MaterialTheme.typography.bodyLarge)
                }
                PingIconButton(onClick = { onRemove(field.name) }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.contact_field_remove),
                    )
                }
            }
        }
        if (fields.isNotEmpty()) Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.contact_field_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(stringResource(R.string.contact_field_value_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        TextButton(
            onClick = {
                onAdd(name, value)
                name = ""
                value = ""
            },
            enabled = name.isNotBlank() && value.isNotBlank(),
        ) {
            Text(stringResource(R.string.action_add_field))
        }
    }
}

/** Newest-first note history with a timestamp and a delete for each line. */
@Composable
private fun NotesSection(
    notes: List<ContactNote>,
    onAdd: (String) -> Unit,
    onDelete: (Int) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    SectionLabel(stringResource(R.string.contact_card_notes))
    PingCard {
        if (notes.isEmpty()) {
            Text(
                text = stringResource(R.string.contact_notes_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        notes.forEachIndexed { i, note ->
            if (i > 0) Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = note.text, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text =
                            stringResource(
                                R.string.contact_note_added,
                                DateUtils.formatDateTime(
                                    context,
                                    note.at,
                                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or
                                        DateUtils.FORMAT_SHOW_TIME,
                                ),
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PingIconButton(onClick = { onDelete(i) }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.contact_note_delete),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.contact_note_hint)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        TextButton(
            onClick = {
                onAdd(draft)
                draft = ""
            },
            enabled = draft.isNotBlank(),
        ) {
            Text(stringResource(R.string.action_add_note))
        }
    }
}

/** Edits every card field plus the private memo; blank cards cannot be saved. */
@Composable
private fun EditContactDialog(
    contact: Contact,
    onSave: (Contact) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(contact.displayName) }
    var phone by remember { mutableStateOf(contact.phone) }
    var email by remember { mutableStateOf(contact.email) }
    var social by remember { mutableStateOf(contact.social) }
    var note by remember { mutableStateOf(contact.note) }
    var memo by remember { mutableStateOf(contact.memo) }
    val updated =
        contact.copy(
            displayName = name.trim(),
            phone = phone.trim(),
            email = email.trim(),
            social = social.trim(),
            note = note.trim(),
            memo = memo.trim(),
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.contact_edit_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                listOf(
                    Triple(R.string.contact_label_name, name) { v: String -> name = v },
                    Triple(R.string.contact_label_phone, phone) { v: String -> phone = v },
                    Triple(R.string.contact_label_email, email) { v: String -> email = v },
                    Triple(R.string.contact_label_social, social) { v: String -> social = v },
                    Triple(R.string.contact_label_note, note) { v: String -> note = v },
                    Triple(R.string.contact_label_memo, memo) { v: String -> memo = v },
                ).forEach { (label, value, set) ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = set,
                        label = { Text(stringResource(label)) },
                        singleLine = label != R.string.contact_label_note && label != R.string.contact_label_memo,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = stringResource(R.string.contact_memo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(updated) }, enabled = !updated.isEmptyCard) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
