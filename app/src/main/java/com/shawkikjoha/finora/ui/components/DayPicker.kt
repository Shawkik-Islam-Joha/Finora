package com.shawkikjoha.finora.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.LocalDate

// Material date picker uses UTC midnight, independent of the phone's zone.
private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(date: LocalDate, close: () -> Unit, choose: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * MILLIS_PER_DAY)
    val selection = picker.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(
                onClick = { selection?.let { choose(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) } },
                enabled = selection != null,
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) } },
    ) { DatePicker(state = picker) }
}
