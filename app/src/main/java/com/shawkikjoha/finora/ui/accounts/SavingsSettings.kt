package com.shawkikjoha.finora.ui.accounts

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore

private val Context.originalStore by preferencesDataStore(name = "savings")
internal val Context.savingsStore get() =
    (applicationContext as? com.shawkikjoha.finora.FinoraApplication)?.active?.value?.savings ?: originalStore
internal val monthlyTarget = longPreferencesKey("monthlyTarget")

internal fun String.latinDigits() = trim().map {
    if (it in '০'..'৯') '0' + (it - '০') else it
}.joinToString("")

internal fun String.savingsRate() = latinDigits().takeIf {
    it.matches(Regex("""[0-9]{1,8}(?:\.[0-9]{1,12})?"""))
}?.toBigDecimal()

internal data class SavingsProfile(
    val institution: String, val nickname: String, val lastFour: String, val rate: String,
) {
    val valid get() = institution.length <= 80 && nickname.length <= 60 &&
        (lastFour.isBlank() || lastFour.latinDigits().matches(Regex("[0-9]{4}"))) &&
        (rate.isBlank() || rate.savingsRate() != null)

    fun save(p: MutablePreferences, id: String) {
        require(valid)
        p[stringPreferencesKey("institution:$id")] = institution.trim()
        p[stringPreferencesKey("nickname:$id")] = nickname.trim()
        p[stringPreferencesKey("digits:$id")] = lastFour.latinDigits()
        p[stringPreferencesKey("rate:$id")] = rate.latinDigits()
    }
}

internal fun Preferences.profile(id: String) = SavingsProfile(
    this[stringPreferencesKey("institution:$id")].orEmpty(),
    this[stringPreferencesKey("nickname:$id")].orEmpty(),
    this[stringPreferencesKey("digits:$id")].orEmpty(),
    this[stringPreferencesKey("rate:$id")].orEmpty(),
)
