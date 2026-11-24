package com.ping.app.ui.components

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.SurfaceRequest
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ping.app.R
import com.ping.app.auth.CustomGesture
import com.ping.app.auth.GestureLibrary
import com.ping.app.auth.PoseKind

/** A button that opens the list of gestures Ping can tell apart. */
@Composable
fun GestureGuideButton(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<PoseKind?>(null) }
    TextButton(onClick = { open = true }, modifier = modifier) {
        Text(stringResource(R.string.gesture_guide_button))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.gesture_guide_title)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    item {
                        Text(
                            stringResource(R.string.gesture_guide_intro),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filter == null,
                                    onClick = { filter = null },
                                    label = { Text(stringResource(R.string.pose_filter_all)) },
                                )
                            }
                            items(PoseKind.entries) { kind ->
                                FilterChip(
                                    selected = filter == kind,
                                    onClick = { filter = kind },
                                    label = { Text(stringResource(kind.label)) },
                                )
                            }
                        }
                    }
                    items(GestureLibrary.browse(filter), key = { it.id }) { pose ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                        ) {
                            Text(
                                pose.emoji,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.width(56.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(pose.name), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

/** What each filter chip says; the library itself only knows the kind. */
@get:StringRes
private val PoseKind.label: Int
    get() =
        when (this) {
            PoseKind.ONE_HAND -> R.string.pose_filter_one_hand
            PoseKind.TWO_HAND -> R.string.pose_filter_two_hand
            PoseKind.MOTION -> R.string.pose_filter_motion
        }

/** The user's saved gestures as chips; tapping one hands its code to [onPick]. Shows nothing when none are saved. */
@Composable
fun SavedGestureChips(
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val saved = remember { CustomGesture.load(context) }
    if (saved.isEmpty()) return
    Text(
        stringResource(R.string.custom_gestures_pick),
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier,
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(saved) { gesture ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SuggestionChip(onClick = { onPick(gesture.code) }, label = { Text(gesture.name) })
                val spoken = gesture.spokenRecipe()
                if (spoken.isNotEmpty()) {
                    TextButton(onClick = { shareRecipe(context, spoken) }) {
                        Text(
                            stringResource(R.string.custom_gesture_share),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

/** Shares the pose names, never the code that matches them. */
private fun shareRecipe(
    context: Context,
    spoken: String,
) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.custom_gesture_share_text, spoken))
    context.startActivity(Intent.createChooser(send, context.getString(R.string.custom_gesture_share_chooser)))
}

/** Front-camera feed shown while a gesture is read; blank until CameraX asks for a surface. */
@Composable
fun GesturePreview(
    surfaceRequest: SurfaceRequest?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .border(2.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraLarge),
    ) {
        surfaceRequest?.let {
            CameraXViewfinder(
                surfaceRequest = it,
                implementationMode = ImplementationMode.EMBEDDED,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
