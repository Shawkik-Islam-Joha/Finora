package com.shawkikjoha.finora.ui.home

import com.shawkikjoha.finora.backup.editPortable
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.originalStore by preferencesDataStore(name = "dashboard")
internal val Context.homeStore get() =
    (applicationContext as? com.shawkikjoha.finora.FinoraApplication)?.active?.value?.home ?: originalStore

internal object HomePreferences {
    private val order = stringPreferencesKey("order")
    private val disabled = stringSetPreferencesKey("disabled")
    private val recent = intPreferencesKey("recent")
    private val period = stringPreferencesKey("period")
    private val month = stringPreferencesKey("month")
    private val masked = booleanPreferencesKey("masked")

    fun decode(p: Preferences): HomeSettings {
        val sections = HomeSection.entries.associateBy { it.name }
        val saved = p[order].orEmpty().split(',').mapNotNull { sections[it] }
        val custom = p[month]?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        val choice = Period.entries.find { it.name == p[period] && (it != Period.CUSTOM || custom != null) }
        return HomeSettings(
            order = (saved + HomeSection.entries).distinct(),
            disabled = p[disabled].orEmpty().mapNotNull { sections[it] }.toSet() + (optionalSections - saved.toSet()),
            recent = p[recent]?.takeIf { it in listOf(3, 5, 10) } ?: 5,
            default = Selection(choice ?: Period.MONTH, if (choice == Period.CUSTOM) custom else null),
            masked = p[masked] ?: false,
        )
    }

    suspend fun save(store: DataStore<Preferences>, settings: HomeSettings) {
        store.editPortable { p ->
            p[order] = settings.order.joinToString(",") { it.name }
            p[disabled] = settings.disabled.map { it.name }.toSet()
            p[recent] = settings.recent
            p[period] = settings.default.period.name
            settings.default.month?.let { p[month] = it.toString() } ?: p.remove(month)
            p[masked] = settings.masked
        }
    }
}

internal data class HomeState(
    val settings: HomeSettings? = null,
    val selection: Selection = Selection(),
    val draft: HomeSettings? = null,
    val saving: Boolean = false,
    val failed: Boolean = false,
)

internal class HomeViewModel(private val store: DataStore<Preferences>) : ViewModel() {
    private val current = MutableStateFlow(HomeState())
    val state = current.asStateFlow()

    init { load() }

    fun load() {
        current.update { it.copy(failed = false) }
        viewModelScope.launch {
            try {
                val settings = HomePreferences.decode(store.data.first())
                current.value = HomeState(settings, settings.default)
            } catch (_: IOException) {
                current.update { it.copy(failed = true) }
            }
        }
    }

    fun select(value: Selection) = current.update { it.copy(selection = value) }

    fun customize(value: HomeSettings?) = current.update {
        if (it.saving) it else it.copy(draft = value, failed = false)
    }

    fun save(value: HomeSettings) {
        val before = current.value
        if (before.saving) return
        current.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            try {
                HomePreferences.save(store, value)
                current.update {
                    it.copy(settings = value, draft = null, saving = false,
                        selection = if (before.draft == null) it.selection else value.default)
                }
            } catch (_: IOException) {
                current.update { it.copy(saving = false, failed = true) }
            }
        }
    }
}
