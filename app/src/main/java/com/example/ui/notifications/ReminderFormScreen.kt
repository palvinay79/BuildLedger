package com.example.ui.notifications

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ProjectEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.domain.util.Formatters
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.ModernSegmentedControl
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderFormScreen(
    reminderId: Long?,
    viewModel: NotificationsViewModel,
    onNavigateBack: () -> Unit,
    onSaved: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isEditing = reminderId != null && reminderId > 0L

    val defaultTomorrow = remember(state.settings.defaultReminderHour, state.settings.defaultReminderMinute) {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, state.settings.defaultReminderHour)
            set(Calendar.MINUTE, state.settings.defaultReminderMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedProjectId by remember { mutableStateOf<Long?>(null) }
    var selectedDateMillis by remember { mutableLongStateOf(defaultTomorrow.timeInMillis) }
    var selectedHour by remember { mutableIntStateOf(state.settings.defaultReminderHour) }
    var selectedMinute by remember { mutableIntStateOf(state.settings.defaultReminderMinute) }
    var repeatType by remember { mutableStateOf(ReminderRepeat.NONE) }
    var customRepeatDaysText by remember { mutableStateOf("3") }
    var priority by remember { mutableStateOf(ReminderPriority.MEDIUM) }
    var isEnabled by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var initialized by remember(reminderId) { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(reminderId) {
        val editId = reminderId
        if (editId != null && !initialized) {
            val existing = viewModel.getReminderOnce(editId)
            if (existing != null) {
                title = existing.title
                description = existing.description
                selectedProjectId = existing.projectId
                val cal = Calendar.getInstance().apply { timeInMillis = existing.scheduledAtMillis }
                selectedDateMillis = existing.scheduledAtMillis
                selectedHour = cal.get(Calendar.HOUR_OF_DAY)
                selectedMinute = cal.get(Calendar.MINUTE)
                repeatType = existing.repeatType
                customRepeatDaysText = existing.customRepeatDays.toString()
                priority = existing.priority
                isEnabled = existing.isEnabled
            }
            initialized = true
        } else if (!isEditing && !initialized) {
            selectedHour = state.settings.defaultReminderHour
            selectedMinute = state.settings.defaultReminderMinute
            initialized = true
        }
    }

    val projectOptions = remember(state.projects) {
        listOf<ProjectEntity?>(null) + state.projects
    }
    val selectedProjectLabel = state.projects.firstOrNull { it.id == selectedProjectId }?.name
        ?: "No specific project"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditing) "Edit Reminder" else "Create Reminder",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it.take(150)
                    errorMessage = null
                },
                label = { Text("Reminder Title *") },
                placeholder = { Text("e.g., Order cement tomorrow at 10 AM") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_title_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it.take(1000) },
                label = { Text("Notes / Description") },
                placeholder = { Text("Supplier phone, site checklist, or payment amount...") },
                minLines = 3,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_description_input")
            )

            DropdownSelectorField(
                label = "Project (Optional)",
                selectedLabel = selectedProjectLabel,
                options = projectOptions,
                optionLabel = { it?.name ?: "No specific project" },
                onOptionSelected = { selectedProjectId = it?.id },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_project_dropdown")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DatePickerOutlinedField(
                    label = "Date *",
                    dateMillis = selectedDateMillis,
                    onDateSelected = { pickedUtc ->
                        selectedDateMillis = pickedUtc
                        errorMessage = null
                    },
                    modifier = Modifier
                        .weight(1.15f)
                        .testTag("reminder_date_picker")
                )

                TimePickerOutlinedField(
                    label = "Time *",
                    hour = selectedHour,
                    minute = selectedMinute,
                    onClick = { showTimePicker = true },
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("reminder_time_picker")
                )
            }

            DropdownSelectorField(
                label = "Repeat Frequency",
                selectedLabel = ReminderRepeat.label(
                    repeatType,
                    customRepeatDaysText.toIntOrNull() ?: 1
                ),
                options = ReminderRepeat.all,
                optionLabel = {
                    if (it == ReminderRepeat.CUSTOM_DAYS) "Custom interval (days)"
                    else ReminderRepeat.label(it)
                },
                onOptionSelected = { repeatType = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_repeat_dropdown")
            )

            if (repeatType == ReminderRepeat.CUSTOM_DAYS) {
                OutlinedTextField(
                    value = customRepeatDaysText,
                    onValueChange = { input ->
                        customRepeatDaysText = input.filter { it.isDigit() }.take(3)
                    },
                    label = { Text("Repeat every N days (1–365)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_custom_days_input")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Priority",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ModernSegmentedControl(
                    items = ReminderPriority.all,
                    selectedItem = priority,
                    itemLabel = { ReminderPriority.label(it) },
                    onItemSelected = { priority = it },
                    itemTestTag = { "reminder_priority_${it.lowercase()}" }
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Reminder Notification",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Trigger a local notification at the scheduled time",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        modifier = Modifier.testTag("reminder_enabled_switch")
                    )
                }
            }

            errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    val combinedMillis = combineDateAndTime(
                        dateMillis = selectedDateMillis,
                        hour24 = selectedHour,
                        minute = selectedMinute
                    )
                    val customDays = (customRepeatDaysText.toIntOrNull() ?: 1).coerceIn(1, 365)
                    viewModel.saveReminder(
                        existingId = reminderId?.takeIf { it > 0L },
                        title = title,
                        description = description,
                        projectId = selectedProjectId,
                        scheduledAtMillis = combinedMillis,
                        repeatType = repeatType,
                        customRepeatDays = customDays,
                        priority = priority,
                        isEnabled = isEnabled
                    ) { result ->
                        result.onSuccess {
                            onSaved(if (isEditing) "Reminder updated" else "Reminder scheduled")
                        }.onFailure { err ->
                            errorMessage = err.message ?: "Could not save reminder"
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("save_reminder_button")
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isEditing) "Save Changes" else "Schedule Reminder",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showTimePicker) {
        TimePickerDialog(
            initialHour = selectedHour,
            initialMinute = selectedMinute,
            onConfirm = { h, m ->
                selectedHour = h
                selectedMinute = m
                errorMessage = null
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false }
        )
    }
}

@Composable
fun TimePickerOutlinedField(
    label: String,
    hour: Int,
    minute: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        OutlinedTextField(
            value = Formatters.formatTimeOfDay(hour, minute),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Filled.AccessTime,
                    contentDescription = "Select $label",
                    modifier = Modifier.size(18.dp)
                )
            },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = onClick)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = false
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Select Time",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TimePicker(state = pickerState)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour, pickerState.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

internal fun combineDateAndTime(dateMillis: Long, hour24: Int, minute: Int): Long {
    // M3 DatePicker returns midnight UTC for the picked date; read Y/M/D in UTC when aligned to UTC midnight
    val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = dateMillis
    }
    val isUtcMidnight = utcCal.get(Calendar.HOUR_OF_DAY) == 0 &&
        utcCal.get(Calendar.MINUTE) == 0 &&
        utcCal.get(Calendar.SECOND) == 0 &&
        utcCal.get(Calendar.MILLISECOND) == 0

    val sourceCal = if (isUtcMidnight) {
        utcCal
    } else {
        Calendar.getInstance().apply { timeInMillis = dateMillis }
    }

    return Calendar.getInstance().apply {
        set(Calendar.YEAR, sourceCal.get(Calendar.YEAR))
        set(Calendar.MONTH, sourceCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, sourceCal.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
