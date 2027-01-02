package com.shawkikjoha.finora.ui

import com.shawkikjoha.finora.BuildConfig
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ReleaseInfo(
    val version: String,
    val build: Int,
    val packageName: String,
    val developer: String,
    val date: LocalDate?,
) {
    val channel: String get() = when {
        date == null -> "Development"
        '-' in version.substringBefore('+') -> "Prerelease"
        else -> "Stable"
    }

    val releaseDate: String get() =
        date?.format(DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH)) ?: "Unreleased"

    companion object {
        fun installed() = ReleaseInfo(
            BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.APPLICATION_ID,
            BuildConfig.DEVELOPER, publicationDate(BuildConfig.DEBUG, BuildConfig.RELEASE_DATE)
        )

        fun publicationDate(debug: Boolean, isoDate: String): LocalDate? =
            if (debug || isoDate.isBlank()) null else LocalDate.parse(isoDate)
    }
}
