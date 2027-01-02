package dev.spojka.transit.feature.search

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.RoutingPreferences
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CommuteWatchDialog(
    route: PinnedRoute,
    existingWatch: CommuteWatchEntity?,
    onSave: (enabled: Boolean, departureMinutesOfDay: Int, daysOfWeekMask: Int, delayThresholdMinutes: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember(existingWatch) { mutableStateOf(existingWatch?.enabled ?: true) }
    val defaultDepMin = existingWatch?.departureMinutesOfDay ?: (7 * 60 + 30)
    val timePickerState = rememberTimePickerState(
        initialHour = (defaultDepMin / 60).coerceIn(0, 23),
        initialMinute = (defaultDepMin % 60).coerceIn(0, 59),
        is24Hour = true,
    )
    var daysMask by remember(existingWatch) {
        mutableStateOf(existingWatch?.daysOfWeekMask ?: CommuteWatchEvaluator.WEEKDAYS_MASK)
    }
    var delayThreshold by remember(existingWatch) {
        mutableStateOf(existingWatch?.delayThresholdMinutes ?: 4)
    }
    val context = LocalContext.current
    var pendingSave by remember { mutableStateOf<List<Int>?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val args = pendingSave
        pendingSave = null
        if (args != null && args.size == 4) {
            onSave(args[0] != 0, args[1], args[2], args[3])
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.commute_watch_dialog_title))
                Text(
                    text = "${route.originLabel} → ${route.destLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.commute_watch_enable_label),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }

                Text(
                    text = stringResource(R.string.commute_watch_departure_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TimePicker(state = timePickerState)

                Text(
                    text = stringResource(R.string.commute_watch_days_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = daysMask == CommuteWatchEvaluator.WEEKDAYS_MASK,
                        onClick = { daysMask = CommuteWatchEvaluator.WEEKDAYS_MASK },
                        label = { Text(stringResource(R.string.commute_watch_days_weekdays)) },
                    )
                    FilterChip(
                        selected = daysMask == CommuteWatchEvaluator.EVERY_DAY_MASK,
                        onClick = { daysMask = CommuteWatchEvaluator.EVERY_DAY_MASK },
                        label = { Text(stringResource(R.string.commute_watch_days_daily)) },
                    )
                }

                Text(
                    text = stringResource(R.string.commute_watch_threshold_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(4, 8).forEach { threshold ->
                        FilterChip(
                            selected = delayThreshold == threshold,
                            onClick = { delayThreshold = threshold },
                            label = { Text(stringResource(R.string.commute_watch_threshold_min, threshold)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minutesOfDay = timePickerState.hour * 60 + timePickerState.minute
                    if (enabled &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingSave = listOf(1, minutesOfDay, daysMask, delayThreshold)
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onSave(enabled, minutesOfDay, daysMask, delayThreshold)
                    }
                },
            ) {
                Text(stringResource(R.string.commute_watch_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.datetime_picker_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DateTimePickerDialog(
    mode: SearchTimeMode,
    initialDate: LocalDate,
    initialTimeSec: Int,
    today: LocalDate,
    onConfirm: (SearchTimeMode, LocalDate, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tomorrow = remember(today) { today.plusDays(1) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("d.M.yyyy") }
    var selectedDate by remember(initialDate) { mutableStateOf(initialDate) }
    var showDatePicker by remember { mutableStateOf(false) }

    val initialHour = ((initialTimeSec / 3600) % 24).coerceIn(0, 23)
    val initialMinute = ((initialTimeSec % 3600) / 60).coerceIn(0, 59)
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )

    val titleRes = if (mode == SearchTimeMode.ARRIVE_BY) {
        R.string.search_time_arrive
    } else {
        R.string.search_time_depart
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedDate == today,
                        onClick = { selectedDate = today },
                        label = { Text(stringResource(R.string.datetime_picker_today)) },
                    )
                    FilterChip(
                        selected = selectedDate == tomorrow,
                        onClick = { selectedDate = tomorrow },
                        label = { Text(stringResource(R.string.datetime_picker_tomorrow)) },
                    )
                    val isCustomDate = selectedDate != today && selectedDate != tomorrow
                    FilterChip(
                        selected = isCustomDate,
                        onClick = { showDatePicker = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = if (isCustomDate) {
                                    selectedDate.format(dateFormatter)
                                } else {
                                    stringResource(R.string.datetime_picker_pick_date)
                                },
                                maxLines = 1,
                            )
                        },
                    )
                }

                TimePicker(state = timePickerState)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosenSec = timePickerState.hour * 3600 + timePickerState.minute * 60
                    onConfirm(mode, selectedDate, chosenSec)
                },
            ) {
                Text(stringResource(R.string.datetime_picker_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.datetime_picker_cancel))
            }
        },
    )

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(R.string.datetime_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.datetime_picker_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SearchParametersBottomSheet(
    preferences: RoutingPreferences,
    onDirectOnlyChange: (Boolean) -> Unit,
    onWheelchairChange: (Boolean) -> Unit,
    onBikesChange: (Boolean) -> Unit = {},
    onLessWalkingChange: (Boolean) -> Unit = {},
    onMaxTransfersChange: (Int) -> Unit,
    onMinTransferSecChange: (Int) -> Unit,
    onToggleRouteType: (RouteType) -> Unit,
    onWalkSpeedChange: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.search_parameters_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_direct_only))
                Switch(checked = preferences.maxTransfers == 0, onCheckedChange = onDirectOnlyChange)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_wheelchair))
                Switch(checked = preferences.wheelchairOnly, onCheckedChange = onWheelchairChange)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_bikes))
                Switch(checked = preferences.bikesOnly, onCheckedChange = onBikesChange)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_less_walking))
                Switch(checked = preferences.lessWalking, onCheckedChange = onLessWalkingChange)
            }

            Text(stringResource(R.string.search_param_max_transfers, preferences.maxTransfers))
            Slider(
                value = preferences.maxTransfers.toFloat(),
                onValueChange = { onMaxTransfersChange(it.roundToInt()) },
                valueRange = 0f..4f,
                steps = 3,
            )

            val transferMin = (preferences.minTransferTimeSec / 60).coerceIn(1, 15)
            Text(stringResource(R.string.search_param_min_transfer, transferMin))
            Slider(
                value = transferMin.toFloat(),
                onValueChange = { onMinTransferSecChange(it.roundToInt() * 60) },
                valueRange = 1f..15f,
                steps = 13,
            )

            Text(stringResource(R.string.search_param_modes), style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val modes = listOf(RouteType.TRAM, RouteType.TROLLEYBUS, RouteType.BUS, RouteType.SUBWAY, RouteType.RAIL)
                modes.forEach { mode ->
                    val style = TransportModeStyles.resolve(mode)
                    val selected = preferences.allowedRouteTypes.isEmpty() || mode in preferences.allowedRouteTypes
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleRouteType(mode) },
                        label = { Text(stringResource(style.labelRes)) },
                    )
                }
            }

            Text(stringResource(R.string.search_param_walk_speed), style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    1.0 to R.string.search_walk_slow,
                    1.35 to R.string.search_walk_normal,
                    1.65 to R.string.search_walk_fast,
                ).forEach { (speed, labelRes) ->
                    FilterChip(
                        selected = abs(preferences.walkSpeedMps - speed) < 0.15,
                        onClick = { onWalkSpeedChange(speed) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            FilledTonalButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_close))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
