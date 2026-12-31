package com.shawkikjoha.finora.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.shawkikjoha.finora.backup.editPortable
import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64
import kotlinx.coroutines.flow.map

internal object ReminderStore {
    val key = stringSetPreferencesKey("reminders-v1")

    // Encode opaque source IDs independently. The final title may contain any separator.
    fun encode(rule: Reminder) = with(rule) {
        listOf(id, time, start ?: "", cadence, paused, link?.kind ?: ReminderKind.PAYMENT,
            link?.let { Base64.getEncoder().encodeToString(it.id.toByteArray()) }.orEmpty(), title)
            .joinToString("|")
    }

    fun decode(values: Set<String>): List<Reminder> {
        val ids = mutableSetOf<String>()
        return values.map { raw ->
            val fields = raw.split('|', limit = 8)
            require(fields.size == 8 && ids.add(fields[0]))
            val kind = ReminderKind.valueOf(fields[5])
            val link = if (kind == ReminderKind.PAYMENT) null
                else ReminderLink(kind, Base64.getDecoder().decode(fields[6]).decodeToString(throwOnInvalidSequence = true))
            Reminder(fields[0], fields[7], LocalTime.parse(fields[1]),
                fields[2].takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                Cadence.valueOf(fields[3]), link, fields[4].toBooleanStrict()).also { require(encode(it) == raw) }
        }
    }

    fun observe(store: DataStore<Preferences>) = store.data.map { decode(it[key].orEmpty()) }

    suspend fun change(store: DataStore<Preferences>, original: Reminder?, updated: Reminder?) {
        val id = requireNotNull(original ?: updated).id
        require(updated == null || updated.id == id)
        store.editPortable { prefs ->
            val current = prefs[key].orEmpty()
            check(decode(current).find { it.id == id } == original)
            val next = current.toMutableSet()
            original?.let { next.remove(encode(it)) }
            updated?.let { next.add(encode(it)) }
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = next
        }
    }
}
