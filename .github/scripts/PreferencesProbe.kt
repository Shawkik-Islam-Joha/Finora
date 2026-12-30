package com.shawkikjoha.finora

import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.ui.home.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

// Compiled against v0.3.0. The historical app and its replacement read the same preferences.
class PreferencesProbe {
    private val store = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext.homeStore
    private val expected = HomeSettings(
        recent = 10, default = Selection(Period.CUSTOM, java.time.YearMonth.of(2025, 6)),
        masked = InstrumentationRegistry.getArguments().getString("masked") == "true",
        disabled = setOf(HomeSection.QUICK),
        order = HomeSection.entries.filter {
            it.name in setOf("QUICK", "FLOW", "SPENDING", "CHART", "ACCOUNTS", "RECENT")
        }.reversed(),
    )

    @Test fun configure() = runBlocking { HomePreferences.save(store, expected) }

    @Test fun preserved() = runBlocking {
        val added = HomeSection.entries.filterNot { it in expected.order }
        assertEquals(expected.copy(order = expected.order + added, disabled = expected.disabled + added),
            HomePreferences.decode(store.data.first()))
    }
}
