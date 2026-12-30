package com.shawkikjoha.finora.ui.accounts

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test

class SavingsSettingsTest {
    @Test fun profileUsesAccountIdAndPreservesLeadingZeros() {
        val p = mutablePreferencesOf()
        val details = SavingsProfile("Bank", "ভ্রমণ", "০০১২", "৭.২৫")
        details.save(p, "a")
        assertEquals(details.copy(lastFour = "0012", rate = "7.25"), p.profile("a"))
        assertEquals("", p.profile("b").lastFour)
        assertFalse(details.copy(lastFour = "12345").valid)
        assertFalse(details.copy(rate = "1e4").valid)
        assertFalse(details.copy(rate = "-2").valid)
    }
}
