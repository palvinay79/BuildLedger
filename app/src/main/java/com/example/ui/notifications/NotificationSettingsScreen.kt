package com.example.ui.notifications

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.repository.NotificationSettings
import com.example.domain.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    viewModel: NotificationsViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var draft by remember { mutableStateOf(state.settings) }
    var syncedFromStore by remember { mutableStateOf(false) }

    var paymentDaysText by remember { mutableStateOf(state.settings.daysBeforePaymentDue.toString()) }
    var deadlineDaysText by remember { mutableStateOf(state.settings.daysBeforeProjectDeadline.toString()) }
    var threshold1Text by remember { mutableStateOf(state.settings.budgetThreshold1.toString()) }
    var threshold2Text by remember { mutableStateOf(state.settings.budgetThreshold2.toString()) }
    var threshold3Text by remember { mutableStateOf(state.settings.budgetThreshold3.toString()) }

    var activeTimePicker by remember { mutableStateOf<TimePickerTarget?>(null) }

    var hasPostPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permGrantedMsg = stringResource(R.string.notif_permission_granted)
    val permDeniedMsg = stringResource(R.string.notif_permission_denied)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPostPermission = granted
        onShowMessage(if (granted) permGrantedMsg else permDeniedMsg)
    }

    LaunchedEffect(state.isLoaded, state.settings.updatedAt) {
        if (state.isLoaded && !syncedFromStore) {
            draft = state.settings
            paymentDaysText = state.settings.daysBeforePaymentDue.toString()
            deadlineDaysText = state.settings.daysBeforeProjectDeadline.toString()
            threshold1Text = state.settings.budgetThreshold1.toString()
            threshold2Text = state.settings.budgetThreshold2.toString()
            threshold3Text = state.settings.budgetThreshold3.toString()
            syncedFromStore = true
        }
    }

    fun persist(updated: NotificationSettings) {
        draft = updated
        viewModel.saveSettings(updated)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.notif_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Android 13+ permission card if denied
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPostPermission) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.notif_permission_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.notif_permission_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.action_enable), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Master Toggle Card
            SettingsSectionCard(title = stringResource(R.string.notif_settings_master)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_settings_enable_all),
                    subtitle = stringResource(R.string.notif_settings_enable_all_sub),
                    checked = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(masterEnabled = it)) },
                    testTag = "settings_master_switch"
                )
            }

            // Category Switches Card
            SettingsSectionCard(title = stringResource(R.string.notif_settings_categories)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_payments),
                    subtitle = "Upcoming, due today, partial & overdue supplier bills",
                    checked = draft.paymentRemindersEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(paymentRemindersEnabled = it)) },
                    testTag = "settings_payment_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_labour),
                    subtitle = "Pending worker wages, weekly settlements & advances",
                    checked = draft.labourRemindersEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(labourRemindersEnabled = it)) },
                    testTag = "settings_labour_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_stock),
                    subtitle = "Notify once when site stock drops to minimum threshold",
                    checked = draft.materialStockAlertsEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(materialStockAlertsEnabled = it)) },
                    testTag = "settings_stock_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_budget),
                    subtitle = "Alerts when project spending crosses your configured milestones",
                    checked = draft.budgetAlertsEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(budgetAlertsEnabled = it)) },
                    testTag = "settings_budget_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_deadlines),
                    subtitle = "Upcoming completion dates and overdue site schedules",
                    checked = draft.projectDeadlineRemindersEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(projectDeadlineRemindersEnabled = it)) },
                    testTag = "settings_deadline_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_channel_custom),
                    subtitle = "Your scheduled reminders and snoozed alerts",
                    checked = draft.customRemindersEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(customRemindersEnabled = it)) },
                    testTag = "settings_custom_switch"
                )
            }

            // Timing & Lead Days
            SettingsSectionCard(title = stringResource(R.string.notif_settings_timing)) {
                TimeSettingRow(
                    title = stringResource(R.string.notif_settings_default_time),
                    subtitle = "Used for new reminders and Tomorrow snooze",
                    timeLabel = Formatters.formatTimeOfDay(draft.defaultReminderHour, draft.defaultReminderMinute),
                    onClick = { activeTimePicker = TimePickerTarget.DEFAULT_REMINDER },
                    testTag = "settings_default_time_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = paymentDaysText,
                        onValueChange = { input -> paymentDaysText = input.filter { it.isDigit() }.take(2) },
                        label = { Text(stringResource(R.string.notif_settings_payment_lead), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_payment_days_input")
                    )
                    OutlinedTextField(
                        value = deadlineDaysText,
                        onValueChange = { input -> deadlineDaysText = input.filter { it.isDigit() }.take(2) },
                        label = { Text(stringResource(R.string.notif_settings_deadline_lead), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_deadline_days_input")
                    )
                }
            }

            // Budget Alert Thresholds
            SettingsSectionCard(title = stringResource(R.string.notif_settings_budget_thresholds)) {
                Text(
                    text = "Receive one deduplicated alert each time a project reaches these budget percentages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = threshold1Text,
                        onValueChange = { input -> threshold1Text = input.filter { it.isDigit() }.take(3) },
                        label = { Text("Alert 1 %", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_budget_t1_input")
                    )
                    OutlinedTextField(
                        value = threshold2Text,
                        onValueChange = { input -> threshold2Text = input.filter { it.isDigit() }.take(3) },
                        label = { Text("Alert 2 %", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_budget_t2_input")
                    )
                    OutlinedTextField(
                        value = threshold3Text,
                        onValueChange = { input -> threshold3Text = input.filter { it.isDigit() }.take(3) },
                        label = { Text("Alert 3 %", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_budget_t3_input")
                    )
                }

                val thresholdsSavedMsg = stringResource(R.string.notif_settings_thresholds_saved)
                Button(
                    onClick = {
                        val updated = draft.copy(
                            daysBeforePaymentDue = (paymentDaysText.toIntOrNull() ?: 3).coerceIn(0, 60),
                            daysBeforeProjectDeadline = (deadlineDaysText.toIntOrNull() ?: 7).coerceIn(0, 90),
                            budgetThreshold1 = (threshold1Text.toIntOrNull() ?: 75).coerceIn(10, 150),
                            budgetThreshold2 = (threshold2Text.toIntOrNull() ?: 90).coerceIn(10, 180),
                            budgetThreshold3 = (threshold3Text.toIntOrNull() ?: 100).coerceIn(10, 200)
                        )
                        val sorted = updated.sortedBudgetThresholds()
                        val normalized = updated.copy(
                            budgetThreshold1 = sorted.getOrElse(0) { 75 },
                            budgetThreshold2 = sorted.getOrElse(1) { 90 },
                            budgetThreshold3 = sorted.getOrElse(2) { 100 }
                        )
                        paymentDaysText = normalized.daysBeforePaymentDue.toString()
                        deadlineDaysText = normalized.daysBeforeProjectDeadline.toString()
                        threshold1Text = normalized.budgetThreshold1.toString()
                        threshold2Text = normalized.budgetThreshold2.toString()
                        threshold3Text = normalized.budgetThreshold3.toString()
                        draft = normalized
                        viewModel.saveSettings(normalized) {
                            onShowMessage(thresholdsSavedMsg)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("save_thresholds_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.notif_settings_save_thresholds),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Quiet Hours Card
            SettingsSectionCard(title = stringResource(R.string.notif_settings_quiet_hours)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_settings_enable_quiet),
                    subtitle = "Silence system tray notifications during rest hours (still saved in Notification Center)",
                    checked = draft.quietHoursEnabled,
                    onCheckedChange = { persist(draft.copy(quietHoursEnabled = it)) },
                    testTag = "settings_quiet_hours_switch"
                )
                if (draft.quietHoursEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TimePickerOutlinedField(
                            label = stringResource(R.string.notif_settings_start_time),
                            hour = draft.quietStartHour,
                            minute = draft.quietStartMinute,
                            onClick = { activeTimePicker = TimePickerTarget.QUIET_START },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_quiet_start_picker")
                        )
                        TimePickerOutlinedField(
                            label = stringResource(R.string.notif_settings_end_time),
                            hour = draft.quietEndHour,
                            minute = draft.quietEndMinute,
                            onClick = { activeTimePicker = TimePickerTarget.QUIET_END },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_quiet_end_picker")
                        )
                    }
                }
            }

            // Sound & Vibration Preferences
            SettingsSectionCard(title = stringResource(R.string.notif_settings_sound_vibration)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_settings_sound),
                    subtitle = "Play alert tone (respects Android Do Not Disturb & system channel settings)",
                    checked = draft.soundEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(soundEnabled = it)) },
                    testTag = "settings_sound_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsSwitchRow(
                    title = stringResource(R.string.notif_settings_vibration),
                    subtitle = "Vibrate on alert arrival when allowed by Android system settings",
                    checked = draft.vibrationEnabled,
                    enabled = draft.masterEnabled,
                    onCheckedChange = { persist(draft.copy(vibrationEnabled = it)) },
                    testTag = "settings_vibration_switch"
                )
            }
        }
    }

    activeTimePicker?.let { target ->
        val (initH, initM) = when (target) {
            TimePickerTarget.DEFAULT_REMINDER -> draft.defaultReminderHour to draft.defaultReminderMinute
            TimePickerTarget.QUIET_START -> draft.quietStartHour to draft.quietStartMinute
            TimePickerTarget.QUIET_END -> draft.quietEndHour to draft.quietEndMinute
        }
        TimePickerDialog(
            initialHour = initH,
            initialMinute = initM,
            onConfirm = { h, m ->
                val updated = when (target) {
                    TimePickerTarget.DEFAULT_REMINDER -> draft.copy(defaultReminderHour = h, defaultReminderMinute = m)
                    TimePickerTarget.QUIET_START -> draft.copy(quietStartHour = h, quietStartMinute = m)
                    TimePickerTarget.QUIET_END -> draft.copy(quietEndHour = h, quietEndMinute = m)
                }
                persist(updated)
                activeTimePicker = null
            },
            onDismiss = { activeTimePicker = null }
        )
    }
}

private enum class TimePickerTarget {
    DEFAULT_REMINDER,
    QUIET_START,
    QUIET_END
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun TimeSettingRow(
    title: String,
    subtitle: String,
    timeLabel: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.AccessTime,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        ) {
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
