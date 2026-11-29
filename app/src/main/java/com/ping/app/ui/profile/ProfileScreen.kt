package com.ping.app.ui.profile

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ping.app.R
import com.ping.app.ui.UiState
import com.ping.app.ui.components.Avatar
import com.ping.app.ui.components.ErrorState
import com.ping.app.ui.components.LoadingState
import com.ping.app.ui.components.PingCard
import com.ping.app.ui.contacts.shareVCards
import com.ping.app.ui.readyValue
import com.ping.app.ui.theme.BrandBrush
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    shareOnOpen: Boolean = false,
    onShareHandled: () -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val profileState by viewModel.profile.collectAsStateWithLifecycle()
    val profile = profileState.readyValue
    val book by viewModel.identities.collectAsStateWithLifecycle()
    val activeIdentity = book?.active
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // Shares the saved card, not unsaved edits, so the file matches what a swap sends.
    suspend fun shareMyCard() {
        val card = viewModel.myCard()
        if (card == null) {
            Toast.makeText(context, R.string.profile_share_empty, Toast.LENGTH_SHORT).show()
        } else {
            shareVCards(context, listOf(card), "my-card.vcf")
        }
    }
    LaunchedEffect(shareOnOpen) {
        // Clearing the flag first would change this key and cancel the share mid-read.
        if (shareOnOpen) {
            shareMyCard()
            onShareHandled()
        }
    }

    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var social by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var loadedKey by rememberSaveable { mutableStateOf<String?>(null) }

    // Seed the editor from the selected card, and re-seed it when the user switches cards.
    LaunchedEffect(activeIdentity?.id, profile) {
        val identity = activeIdentity
        val key = identity?.id ?: "profile"
        if (key == loadedKey) return@LaunchedEffect
        if (identity != null) {
            name = identity.displayName
            phone = identity.phone
            email = identity.email
            social = identity.social
            note = identity.note
        } else if (profile != null) {
            name = profile.displayName
            phone = profile.phone
            email = profile.email
            social = profile.social
            note = profile.note
        } else {
            return@LaunchedEffect
        }
        loadedKey = key
    }

    // A failed local read has no honest retry here: reopening the screen reads the card again.
    when (profileState) {
        is UiState.Loading -> {
            LoadingState(stringResource(R.string.state_loading))
            return
        }
        is UiState.Failed -> {
            ErrorState(stringResource(R.string.profile_load_failed))
            return
        }
        is UiState.Ready -> Unit
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
    ) {
        val cards = book
        if (cards != null && cards.identities.isNotEmpty()) {
            IdentitySwitcher(
                book = cards,
                onSelect = viewModel::selectIdentity,
                onAdd = viewModel::addIdentity,
                onRename = viewModel::renameIdentity,
                onDelete = viewModel::deleteIdentity,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // What the other phone receives, updated as you type.
        Text(
            text = stringResource(R.string.profile_preview_label).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(BrandBrush)
                    .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(name = name, size = 56.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = name.ifBlank { stringResource(R.string.profile_title) },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                    )
                    Text(
                        text =
                            listOf(phone, email)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                                .ifBlank { stringResource(R.string.profile_subtitle) },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            if (social.isNotBlank() || note.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                if (social.isNotBlank()) Text(social, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                if (note.isNotBlank()) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        PingCard {
            ProfileField(name, { name = it }, R.string.hint_name, Icons.Default.Person, KeyboardType.Text)
            ProfileField(phone, { phone = it }, R.string.hint_phone, Icons.Default.Phone, KeyboardType.Phone)
            ProfileField(email, { email = it }, R.string.hint_email, Icons.Default.Email, KeyboardType.Email)
            ProfileField(social, { social = it }, R.string.hint_social, Icons.Default.Share, KeyboardType.Uri)
            ProfileField(
                note,
                { note = it },
                R.string.hint_note,
                Icons.Default.Info,
                KeyboardType.Text,
                singleLine = false,
            )
        }
        Text(
            text = stringResource(R.string.profile_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                if (name.isBlank()) {
                    Toast.makeText(context, R.string.profile_name_required, Toast.LENGTH_SHORT).show()
                    return@Button
                }
                viewModel.save(
                    name = name.trim(),
                    phone = phone.trim(),
                    email = email.trim(),
                    social = social.trim(),
                    note = note.trim(),
                )
                Toast.makeText(context, R.string.profile_saved, Toast.LENGTH_SHORT).show()
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Text(stringResource(R.string.profile_save))
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = { scope.launch { shareMyCard() } },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.profile_share_card))
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = {
                scope.launch {
                    val file = viewModel.exportDiagnostics()
                    if (file == null) {
                        Toast.makeText(context, R.string.profile_export_failed, Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    try {
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                        val send =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "Ping diagnostics")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        context.startActivity(
                            Intent.createChooser(
                                send,
                                resources.getString(R.string.profile_export_diagnostics_chooser),
                            ),
                        )
                    } catch (e: Exception) {
                        Toast.makeText(context, R.string.profile_export_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Icon(Icons.Default.Info, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.profile_export_diagnostics))
        }
    }
}

@Composable
private fun ProfileField(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    icon: ImageVector,
    keyboard: KeyboardType,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        maxLines = if (singleLine) 1 else 3,
    )
}
