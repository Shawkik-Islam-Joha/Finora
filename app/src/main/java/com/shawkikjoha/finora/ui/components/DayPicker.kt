package com.shawkikjoha.finora.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

// Material date picker uses UTC midnight, independent of the phone's zone.
private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(date: LocalDate, close: () -> Unit, latest: LocalDate? = null, choose: (LocalDate) -> Unit) {
    val compact = LocalConfiguration.current.screenHeightDp < 500 || LocalDensity.current.fontScale >= 1.5f
    val allowed = remember(latest) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                latest == null || utcTimeMillis <= latest.toEpochDay() * MILLIS_PER_DAY
            override fun isSelectableYear(year: Int) = latest == null || year <= latest.year
        }
    }
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * MILLIS_PER_DAY,
        initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker, selectableDates = allowed)
    val selection = picker.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(
                onClick = { selection?.let { choose(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) } },
                enabled = selection != null && allowed.isSelectableDate(selection),
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) } },
    ) { if (compact) DatePicker(state = picker, title = null, headline = null) else DatePicker(state = picker) }
}
