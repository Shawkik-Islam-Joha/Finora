package com.shawkikjoha.finora.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal enum class DateStyle(val label: String, private val pattern: String?) {
    SYSTEM("System", null), DMY("DD/MM/YYYY", "dd/MM/uuuu"),
    MDY("MM/DD/YYYY", "MM/dd/uuuu"), ISO("YYYY-MM-DD", "uuuu-MM-dd"),
    LONG("D MMM YYYY", "d MMM uuuu");

    fun formatter(locale: Locale) = pattern?.let { DateTimeFormatter.ofPattern(it, locale) }
        ?: DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
}

internal enum class ClockStyle(val label: String) {
    SYSTEM("System"), TWELVE("12-hour"), TWENTY_FOUR("24-hour")
}

internal data class DisplayFormats(
    val day: DateStyle = DateStyle.SYSTEM,
    val clock: ClockStyle = ClockStyle.SYSTEM,
    val system24: Boolean = false,
    val locale: Locale = Locale.getDefault(),
) {
    val use24 = if (clock == ClockStyle.SYSTEM) system24 else clock == ClockStyle.TWENTY_FOUR
    val date = day.formatter(locale)
    val chartDate = if (day == DateStyle.SYSTEM) DateStyle.LONG.formatter(locale) else date
    val time = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a", locale)
    val stamp = java.time.format.DateTimeFormatterBuilder().append(date).appendLiteral(" · ")
        .append(time).toFormatter(locale)
}

// Application-wide display state, independent of the stored ledger and scheduling formats.
internal var displayFormats by mutableStateOf(DisplayFormats())
