package com.periodicalarm.feature.alarmedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// ─────────────────────────────────────────────────────────────────────────────
// Route
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun AlarmEditRoute(
    onNavigateBack: () -> Unit,
    viewModel: AlarmEditViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) onNavigateBack()
    }

    AlarmEditScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onHourChanged = viewModel::onHourChanged,
        onMinuteChanged = viewModel::onMinuteChanged,
        onGapDaysChanged = viewModel::onGapDaysChanged,
        onStartDateChanged = viewModel::onStartDateChanged,
        onLabelChanged = viewModel::onLabelChanged,
        onSave = viewModel::saveAlarm,
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Screen
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmEditScreen(
    uiState: AlarmEditUiState,
    onNavigateBack: () -> Unit,
    onHourChanged: (Int) -> Unit,
    onMinuteChanged: (Int) -> Unit,
    onGapDaysChanged: (Int) -> Unit,
    onStartDateChanged: (Long) -> Unit,
    onLabelChanged: (String) -> Unit,
    onSave: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (uiState.isLoading) "Alarm" else "Set Alarm") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { paddingValues ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            return@Scaffold
        }

        val timePickerState = rememberTimePickerState(
            initialHour = uiState.hour,
            initialMinute = uiState.minute,
            is24Hour = false,
        )

        LaunchedEffect(timePickerState.hour, timePickerState.minute) {
            onHourChanged(timePickerState.hour)
            onMinuteChanged(timePickerState.minute)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            // ── Start date ───────────────────────────────────────────────────
            SectionCard(title = "Start Date") {
                StartDatePicker(
                    epochDay = uiState.startDateEpochDay,
                    onDateSelected = onStartDateChanged,
                )
            }

            // ── Alarm time ───────────────────────────────────────────────────
            SectionCard(title = "Alarm Time") {
                TimePicker(
                    state = timePickerState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ── Days gap ─────────────────────────────────────────────────────
            SectionCard(title = "Days Gap") {
                GapDaysPicker(
                    gapDays = uiState.gapDays,
                    startDateEpochDay = uiState.startDateEpochDay,
                    hour = timePickerState.hour,
                    minute = timePickerState.minute,
                    onGapDaysChanged = onGapDaysChanged,
                )
            }

            // ── Reminder message ─────────────────────────────────────────────
            SectionCard(title = "Reminder Message") {
                val keyboardController = LocalSoftwareKeyboardController.current
                OutlinedTextField(
                    value = uiState.label,
                    onValueChange = onLabelChanged,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("e.g. Take medication, Water plants…") },
                    label = { Text("Message (optional)") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { keyboardController?.hide() }
                    ),
                    maxLines = 3,
                )
            }

            // ── Save ─────────────────────────────────────────────────────────
            Button(
                onClick = onSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Save Alarm", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Start Date Picker
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartDatePicker(
    epochDay: Long,
    onDateSelected: (Long) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }

    val selectedDate = LocalDate.ofEpochDay(epochDay)
    val formatter = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = selectedDate.format(formatter),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            val today = LocalDate.now()
            val label = when (selectedDate) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> "${selectedDate.until(today).days.let { if (it < 0) "${-it} days from now" else "Past date" }}"
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { showDialog = true }) {
            Icon(
                Icons.Default.CalendarMonth,
                contentDescription = "Pick start date",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }

    if (showDialog) {
        // DatePicker uses epoch-milliseconds at midnight UTC
        val initialMs = selectedDate.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMs)

        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    datePickerState.selectedDateMillis?.let { ms ->
                        // Convert millis-UTC back to epoch-day
                        val day = LocalDate.ofEpochDay(ms / 86_400_000L)
                        onDateSelected(day.toEpochDay())
                    }
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Days Gap Picker
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GapDaysPicker(
    gapDays: Int,
    startDateEpochDay: Long,
    hour: Int,
    minute: Int,
    onGapDaysChanged: (Int) -> Unit,
) {
    val intervalDays = gapDays + 1L
    val startDate = LocalDate.ofEpochDay(startDateEpochDay)
    val ringTime = java.time.LocalTime.of(hour, minute)
    val now = java.time.LocalDateTime.now()

    // Mirror the exact scheduler logic: start from startDate itself,
    // advance by intervalDays only if that date/time is already past.
    var firstRingDate = startDate
    while (!java.time.LocalDateTime.of(firstRingDate, ringTime).isAfter(now)) {
        firstRingDate = firstRingDate.plusDays(intervalDays)
    }

    val formatter = DateTimeFormatter.ofPattern("d MMM")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

        // Explanation label
        Text(
            text = when (gapDays) {
                0 -> "No gap — rings every day starting ${firstRingDate.format(formatter)}"
                1 -> "1-day gap — rings every 2nd day, first on ${firstRingDate.format(formatter)}"
                else -> "$gapDays-day gap — rings every ${intervalDays}rd day, first on ${firstRingDate.format(formatter)}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Numeric stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            IconButton(
                onClick = { onGapDaysChanged(gapDays - 1) },
                enabled = gapDays > 0,
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Decrease gap")
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = gapDays.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (gapDays == 1) "day gap" else "days gap",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(onClick = { onGapDaysChanged(gapDays + 1) }) {
                Icon(Icons.Default.Add, contentDescription = "Increase gap")
            }
        }

        // Quick-select chips
        // 0 = every day, 1 = every 2nd day, 2 = every 3rd day, etc.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            listOf(0, 1, 2, 4, 6, 13).forEach { preset ->
                FilterChip(
                    selected = gapDays == preset,
                    onClick = { onGapDaysChanged(preset) },
                    label = {
                        Text(
                            when (preset) {
                                0 -> "Daily"
                                1 -> "1-day"
                                2 -> "2-day"
                                4 -> "4-day"
                                6 -> "Weekly"  // gap of 6 → fires every 7th day
                                13 -> "Bi-weekly" // gap of 13 → fires every 14th day
                                else -> "${preset}d"
                            }
                        )
                    },
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Section card wrapper
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            content()
        }
    }
}
