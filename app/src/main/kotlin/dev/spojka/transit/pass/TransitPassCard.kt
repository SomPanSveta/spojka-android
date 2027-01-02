package dev.spojka.transit.pass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.spojka.transit.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * Self-contained Transit Pass / Električenka validity card displayed in the More Overview screen.
 * Allows saving 1+ passes with quick presets (+30d / +90d / +365d) or manual date entry,
 * attaching an offline QR / ticket image, and opening a full-screen high-brightness ticket viewer.
 */
@Composable
fun TransitPassCard(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val storage = remember(context) { TransitPassStorage(context) }
    val scope = rememberCoroutineScope()
    var passes by remember(storage) { mutableStateOf(storage.getAll()) }
    var showDialog by remember { mutableStateOf(false) }
    var editingPass by remember { mutableStateOf<TransitPass?>(null) }
    var viewingPass by remember { mutableStateOf<TransitPass?>(null) }
    var mediaReloadToken by remember { mutableIntStateOf(0) }
    val today = remember { LocalDate.now() }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ConfirmationNumber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pass_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.pass_card_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        editingPass = null
                        showDialog = true
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.pass_add_action),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (passes.isEmpty()) {
                Text(
                    text = stringResource(R.string.pass_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        editingPass = null
                        showDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.pass_add_action))
                }
            } else {
                passes.forEachIndexed { index, pass ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    TransitPassRow(
                        pass = pass,
                        today = today,
                        onEdit = {
                            editingPass = pass
                            showDialog = true
                        },
                        onShowTicket = {
                            viewingPass = pass
                        },
                        onDelete = {
                            passes = storage.delete(pass.id)
                        },
                    )
                }
            }
        }
    }

    if (showDialog) {
        TransitPassEditorDialog(
            initialPass = editingPass,
            today = today,
            onDismiss = {
                showDialog = false
                editingPass = null
            },
            onSave = { name, expiryDate, pendingMediaUri, removeExistingMedia ->
                val currentEditing = editingPass
                val passId = currentEditing?.id ?: UUID.randomUUID().toString()
                scope.launch {
                    val finalMediaPath = when {
                        pendingMediaUri != null -> withContext(Dispatchers.IO) {
                            TransitPassMediaStore.importFromUri(context, passId, pendingMediaUri)
                        } ?: currentEditing?.mediaPath
                        removeExistingMedia -> null
                        else -> currentEditing?.mediaPath
                    }
                    val target = TransitPass(
                        id = passId,
                        name = name,
                        expiryDate = expiryDate,
                        mediaPath = finalMediaPath,
                    )
                    passes = storage.upsert(target)
                    mediaReloadToken++
                    showDialog = false
                    editingPass = null
                }
            },
            onDelete = editingPass?.let { existing ->
                {
                    passes = storage.delete(existing.id)
                    showDialog = false
                    editingPass = null
                }
            },
        )
    }

    viewingPass?.let { activePass ->
        TransitPassViewerDialog(
            pass = activePass,
            reloadToken = mediaReloadToken,
            onDismiss = { viewingPass = null },
        )
    }
}

@Composable
private fun TransitPassRow(
    pass: TransitPass,
    today: LocalDate,
    onEdit: () -> Unit,
    onShowTicket: () -> Unit,
    onDelete: () -> Unit,
) {
    val days = TransitPassLogic.daysRemaining(pass.expiryDate, today)
    val status = TransitPassLogic.statusFor(pass.expiryDate, today)

    val badgeContainer = when (status) {
        PassExpiryStatus.EXPIRED -> MaterialTheme.colorScheme.errorContainer
        PassExpiryStatus.EXPIRES_TODAY,
        PassExpiryStatus.EXPIRING_SOON,
        -> MaterialTheme.colorScheme.tertiaryContainer
        PassExpiryStatus.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeContent = when (status) {
        PassExpiryStatus.EXPIRED -> MaterialTheme.colorScheme.onErrorContainer
        PassExpiryStatus.EXPIRES_TODAY,
        PassExpiryStatus.EXPIRING_SOON,
        -> MaterialTheme.colorScheme.onTertiaryContainer
        PassExpiryStatus.ACTIVE -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    val badgeLabel = when {
        days < 0L -> stringResource(R.string.pass_status_expired)
        days == 0L -> stringResource(R.string.pass_status_today)
        days == 1L -> stringResource(R.string.pass_status_one_day)
        days in 2L..4L -> stringResource(R.string.pass_status_few_days, days.toInt())
        else -> stringResource(R.string.pass_status_many_days, days.toInt())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pass.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.pass_valid_until,
                        TransitPassLogic.formatDisplayDate(pass.expiryDate),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                color = badgeContainer,
                contentColor = badgeContent,
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.pass_delete_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (!pass.mediaPath.isNullOrBlank()) {
            FilledTonalButton(
                onClick = onShowTicket,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pass_show_ticket_qr),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransitPassEditorDialog(
    initialPass: TransitPass?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        expiryDate: LocalDate,
        pendingMediaUri: Uri?,
        removeExistingMedia: Boolean,
    ) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val defaultDate = initialPass?.expiryDate ?: today.plusDays(30)
    var nameText by remember(initialPass) { mutableStateOf(initialPass?.name.orEmpty()) }
    var dateText by remember(initialPass) {
        mutableStateOf(TransitPassLogic.formatDisplayDate(defaultDate))
    }
    var selectedPresetDays by remember(initialPass) {
        mutableStateOf<Long?>(if (initialPass == null) 30L else null)
    }
    var pendingMediaUri by remember(initialPass) { mutableStateOf<Uri?>(null) }
    var removeExistingMedia by remember(initialPass) { mutableStateOf(false) }
    var showValidationError by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            pendingMediaUri = uri
            removeExistingMedia = false
        }
    }

    val hasExistingMedia = !initialPass?.mediaPath.isNullOrBlank() && !removeExistingMedia
    val hasAnyMedia = pendingMediaUri != null || hasExistingMedia

    val parsedDate = remember(dateText) { TransitPassLogic.parseFlexibleDate(dateText) }
    val isNameValid = nameText.trim().isNotEmpty()
    val isDateValid = parsedDate != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (initialPass == null) R.string.pass_dialog_add_title else R.string.pass_dialog_edit_title,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        showValidationError = false
                    },
                    label = { Text(stringResource(R.string.pass_name_label)) },
                    placeholder = { Text(stringResource(R.string.pass_name_placeholder)) },
                    singleLine = true,
                    isError = showValidationError && !isNameValid,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(R.string.pass_presets_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        30L to R.string.pass_preset_30d,
                        90L to R.string.pass_preset_90d,
                        365L to R.string.pass_preset_365d,
                    ).forEach { (days, labelRes) ->
                        FilterChip(
                            selected = selectedPresetDays == days,
                            onClick = {
                                selectedPresetDays = days
                                dateText = TransitPassLogic.formatDisplayDate(today.plusDays(days))
                                showValidationError = false
                            },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }

                OutlinedTextField(
                    value = dateText,
                    onValueChange = {
                        dateText = it
                        selectedPresetDays = null
                        showValidationError = false
                    },
                    label = { Text(stringResource(R.string.pass_expiry_label)) },
                    placeholder = { Text("31.12.2026") },
                    supportingText = {
                        Text(
                            text = stringResource(
                                if (showValidationError && !isDateValid) {
                                    R.string.pass_expiry_invalid
                                } else {
                                    R.string.pass_expiry_hint
                                },
                            ),
                        )
                    },
                    singleLine = true,
                    isError = showValidationError && !isDateValid,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )

                Text(
                    text = stringResource(R.string.pass_media_section_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (hasAnyMedia) {
                    Text(
                        text = stringResource(
                            if (pendingMediaUri != null) {
                                R.string.pass_media_pending_hint
                            } else {
                                R.string.pass_media_attached_hint
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (hasAnyMedia) R.string.pass_media_change_action else R.string.pass_media_attach_action,
                            ),
                        )
                    }
                    if (hasAnyMedia) {
                        TextButton(
                            onClick = {
                                pendingMediaUri = null
                                removeExistingMedia = true
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.pass_media_remove_action),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = nameText.trim()
                    if (trimmedName.isNotEmpty() && parsedDate != null) {
                        onSave(trimmedName, parsedDate, pendingMediaUri, removeExistingMedia)
                    } else {
                        showValidationError = true
                    }
                },
            ) {
                Text(stringResource(R.string.pass_save_action))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(
                            text = stringResource(R.string.pass_delete_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.pass_cancel_action))
                }
            }
        },
    )
}

@Composable
private fun TransitPassViewerDialog(
    pass: TransitPass,
    reloadToken: Int,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val context = LocalContext.current
        val view = LocalView.current

        DisposableEffect(Unit) {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            val activityWindow = context.findActivity()?.window
            val windows = listOfNotNull(dialogWindow, activityWindow).distinct()
            val previousBrightness = windows.associateWith { it.attributes.screenBrightness }
            windows.forEach { window ->
                val lp = window.attributes
                lp.screenBrightness = 1f
                window.attributes = lp
            }
            onDispose {
                previousBrightness.forEach { (window, original) ->
                    val lp = window.attributes
                    lp.screenBrightness = original
                    window.attributes = lp
                }
            }
        }

        val mediaPath = pass.mediaPath
        val loadedBitmap by produceState<ImageBitmap?>(
            initialValue = null,
            key1 = mediaPath,
            key2 = reloadToken,
        ) {
            value = if (mediaPath.isNullOrBlank()) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(mediaPath)
                        if (file.exists()) {
                            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        } else {
                            null
                        }
                    }.getOrNull()
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.White,
            contentColor = Color.Black,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .safeDrawingPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pass.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.pass_valid_until,
                                TransitPassLogic.formatDisplayDate(pass.expiryDate),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF424242),
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.pass_viewer_close),
                            tint = Color.Black,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = loadedBitmap
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = pass.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.pass_viewer_missing_image),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF616161),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessHigh,
                        contentDescription = null,
                        tint = Color(0xFF424242),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.pass_viewer_brightness_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF424242),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.pass_viewer_close),
                            color = Color.Black,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
