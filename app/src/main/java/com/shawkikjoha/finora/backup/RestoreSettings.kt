package com.shawkikjoha.finora.backup

import android.util.JsonReader
import androidx.datastore.preferences.core.*
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.TransactionKind
import com.shawkikjoha.finora.ui.accounts.profile
import com.shawkikjoha.finora.ui.home.HomeSection
import com.shawkikjoha.finora.ui.home.Period
import com.shawkikjoha.finora.ui.transactions.QuickTemplate
import java.time.YearMonth

private fun JsonReader.strings(): Set<String> {
    val values = linkedSetOf<String>()
    beginArray()
    while (hasNext()) require(values.add(text()))
    endArray()
    return values
}

private fun validateTemplates(values: Set<String>) {
    val ids = mutableSetOf<String>()
    for (raw in values) {
        val template = QuickTemplate.decode(raw)
        val draft = template.draft
        require(template.name.isNotBlank() && template.name.length <= 60 && draft.id.isNotBlank() && ids.add(draft.id))
        require((draft.parsedAmount() ?: Bdt.ZERO) > Bdt.ZERO && !draft.source.isNullOrBlank())
        when (draft.kind) {
            TransactionKind.TRANSFER -> require(draft.category == null && !draft.destination.isNullOrBlank() &&
                draft.destination != draft.source)
            TransactionKind.EXPENSE, TransactionKind.INCOME -> require(draft.destination == null)
            else -> error("Unsupported Quick Add action")
        }
    }
}

internal fun JsonReader.readSettings(meta: Metadata): Map<String, Preferences> {
    val result = mutableMapOf<String, Preferences>()
    fields { store ->
        val prefs = mutablePreferencesOf()
        val keys = fields { key ->
            when (store) {
                "dashboard" -> when (key) {
                    "order" -> prefs[stringPreferencesKey(key)] = text().also {
                        val sections = it.split(',').map(HomeSection::valueOf)
                        require(sections.distinct().size == sections.size)
                    }
                    "disabled" -> prefs[stringSetPreferencesKey(key)] = strings().also { it.forEach { section -> HomeSection.valueOf(section) } }
                    "recent" -> prefs[intPreferencesKey(key)] = integer().also { require(it in listOf(3L,5L,10L)) }.toInt()
                    "period" -> prefs[stringPreferencesKey(key)] = text().also { Period.valueOf(it) }
                    "month" -> prefs[stringPreferencesKey(key)] = text().also { YearMonth.parse(it) }
                    "masked" -> prefs[booleanPreferencesKey(key)] = nextBoolean()
                    "quick-add-v1" -> prefs[stringSetPreferencesKey(key)] = strings().also(::validateTemplates)
                    "reminders-v1" -> prefs[stringSetPreferencesKey(key)] = strings().also { com.shawkikjoha.finora.data.ReminderStore.decode(it) }
                    "appearance-v1" -> prefs[stringPreferencesKey(key)] = text().also { com.shawkikjoha.finora.ui.theme.Appearance.decode(it) }
                    else -> error("Unknown Home preference")
                }
                "savings" -> if (key == "monthlyTarget") {
                    prefs[longPreferencesKey(key)] = integer().also { require(it > 0) }
                } else {
                    require(key.substringBefore(':') in setOf("digits", "nickname", "institution", "rate") &&
                        key.substringAfter(':', "").isNotBlank())
                    prefs[stringPreferencesKey(key)] = text()
                }
                else -> error("Unknown store")
            }
        }
        require(keys.size.toLong() == meta.preferences.getValue(store))
        if (store == "savings") keys.filter { ':' in it }.forEach { require(prefs.profile(it.substringAfter(':')).valid) }
        if (prefs[stringPreferencesKey("period")] == "CUSTOM") require("month" in keys)
        result[store] = prefs.toPreferences()
    }
    require(result.keys == meta.preferences.keys)
    return result
}
