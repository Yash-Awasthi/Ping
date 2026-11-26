package com.ping.app.ui.contacts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.model.Contact
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.components.PingIconButton

/**
 * The post-import duplicate review: one card per group with why it was grouped, a field
 * comparison, a "keep this one" choice, and Merge / Keep both. Every group and every action
 * carries a spoken description, and the choices form a radio group so TalkBack announces the
 * selection instead of leaving it to colour alone.
 */
@Composable
fun DuplicateReviewScreen(
    groups: List<DuplicateGroup>,
    onMerge: (DuplicateGroup, Contact) -> Unit,
    onKeepBoth: (DuplicateGroup) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val choices = remember { mutableStateMapOf<String, String>() }
    val separator = stringResource(R.string.duplicates_value_separator)
    val missing = stringResource(R.string.duplicates_missing_value)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.duplicates_review_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.duplicates_review_subtitle,
                            groups.size,
                            groups.size,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PingIconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.duplicates_close))
            }
        }
        if (groups.isEmpty()) {
            Text(
                text = stringResource(R.string.duplicates_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(groups, key = { it.key }) { group ->
                    val keepId = choices[group.key] ?: group.keep.id
                    DuplicateGroupCard(
                        group = group,
                        keepId = keepId,
                        separator = separator,
                        missing = missing,
                        onChoose = { choices[group.key] = it },
                        onMerge = { onMerge(group, group.contacts.first { it.id == keepId }) },
                        onKeepBoth = { onKeepBoth(group) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    keepId: String,
    separator: String,
    missing: String,
    onChoose: (String) -> Unit,
    onMerge: () -> Unit,
    onKeepBoth: () -> Unit,
) {
    val unknown = stringResource(R.string.contact_unknown_name)
    val reason = reasonLabel(group.reason)
    val header =
        pluralStringResource(
            R.plurals.duplicates_group_description,
            group.contacts.size,
            group.contacts.size,
            reason,
        )
    val survivor = group.contacts.firstOrNull { it.id == keepId }
    val keepName = (survivor?.displayName ?: "").ifBlank { unknown }
    val mergeDescription = stringResource(R.string.duplicates_merge_description, keepName)
    val keepBothDescription = stringResource(R.string.duplicates_keep_both_description)

    PingCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = header },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = header,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(modifier = Modifier.selectableGroup()) {
            group.contacts.forEach { contact ->
                val name = contact.displayName.ifBlank { unknown }
                val selected = contact.id == keepId
                val chooseText = stringResource(R.string.duplicates_choose_survivor, name)
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .semantics(mergeDescendants = true) { contentDescription = chooseText }
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onChoose(contact.id) },
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val summary = contactSummary(contact, separator)
                        if (summary.isNotBlank()) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        ContactFieldComparison(group = group, separator = separator, missing = missing)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = onMerge,
                modifier = Modifier.semantics { contentDescription = mergeDescription },
            ) {
                Text(stringResource(R.string.duplicates_merge))
            }
            TextButton(
                onClick = onKeepBoth,
                modifier = Modifier.semantics { contentDescription = keepBothDescription },
            ) {
                Text(stringResource(R.string.duplicates_keep_both))
            }
        }
    }
}

/** The values each card holds, only for fields where at least one card has something. */
@Composable
private fun ContactFieldComparison(
    group: DuplicateGroup,
    separator: String,
    missing: String,
) {
    val fields =
        listOf(
            stringResource(R.string.contact_label_name) to group.contacts.map { it.displayName },
            stringResource(R.string.contact_label_phone) to group.contacts.map { it.phone },
            stringResource(R.string.contact_label_email) to group.contacts.map { it.email },
            stringResource(R.string.contact_label_social) to group.contacts.map { it.social },
            stringResource(R.string.contact_label_note) to group.contacts.map { it.note },
            stringResource(R.string.contact_label_memo) to group.contacts.map { it.memo },
        )
    fields
        .filter { (_, values) -> values.any { it.isNotBlank() } }
        .forEach { (label, values) ->
            Text(
                text =
                    stringResource(
                        R.string.duplicates_comparison_row,
                        label,
                        values.joinToString(separator) { it.ifBlank { missing } },
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
}

@Composable
private fun reasonLabel(reason: DuplicateReason): String =
    stringResource(
        when (reason) {
            DuplicateReason.PHONE -> R.string.duplicates_reason_phone
            DuplicateReason.EMAIL -> R.string.duplicates_reason_email
            DuplicateReason.NAME -> R.string.duplicates_reason_name
            DuplicateReason.SOCIAL -> R.string.duplicates_reason_social
        },
    )

/** The fields that say who this is, for the row under the name. */
private fun contactSummary(
    contact: Contact,
    separator: String,
): String =
    listOf(contact.phone, contact.email, contact.social)
        .filter { it.isNotBlank() }
        .joinToString(separator)
