package com.shawkikjoha.finora.updates

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import java.io.ByteArrayOutputStream
import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun automaticChecksDefaultToWeeklyAndRespectSavedChoices() {
        val defaults = emptyPreferences()
        assertTrue(defaults.automaticChecks)
        assertEquals(7, defaults.checkIntervalDays)
        val disabled = preferencesOf(automatic to false, days to 30)
        assertFalse(disabled.automaticChecks)
        assertEquals(30, disabled.checkIntervalDays)
        val daily = preferencesOf(days to 1)
        assertTrue(daily.automaticChecks)
        assertEquals(1, daily.checkIntervalDays)
    }

    private fun release(v: String, draft: Boolean = false, preview: Boolean = false) = """
        {"tag_name":"v$v","draft":$draft,"prerelease":$preview,"published_at":"2027-01-02T08:22:18Z",
        "body":"Highlights","assets":[{"name":"Finora-$v.apk","size":3,"state":"uploaded",
        "browser_download_url":"$HISTORY/download/v$v/Finora-$v.apk",
        "digest":"sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"}]}
    """

    @Test fun channelsAndSemanticOrdering() {
        val feed = listOf(release("2.0.0", draft = true), release("1.11.0-rc.2"),
            release("1.10.0"), release("1.9.0"), release("1.11.0-rc.10"), release("1.12.0", preview = true))
        fun pick(count: Int, previews: Boolean) =
            latest(feed.take(count).joinToString(",", "[", "]"), "1.2.0", previews)?.version?.name
        assertEquals("1.10.0", pick(6, false))
        assertEquals("1.12.0", pick(6, true))
        assertEquals("1.11.0-rc.10", pick(5, true))
        assertNull(latest("[${release("1.0.0")}]", "1.0.0", true))
        assertNull(latest("[${release("1.0.0-rc.1")}]", "1.0.0", true))
        assertNull(Version.parse("01.2.3"))
        assertNull(Version.parse("1.0.1/../../file"))
    }

    @Test fun fixedRequestAndRedirectBoundary() {
        assertEquals("https://api.github.com/repos/Shawkik-Islam-Joha/Finora/releases?per_page=100", FEED)
        val host = "release-assets.githubusercontent.com"
        val path = "/github-production-release-asset/1/file"
        assertTrue(allowedRedirect(URI("https://$host$path?token=1")))
        for (url in listOf("http://$host$path", "https://$host.evil.test$path",
            "https://$host@evil.test$path", "https://$host/other", "https://$host:443$path"))
            assertFalse(allowedRedirect(URI(url)))
        val json = "[${release("1.1.0")}]"
        for (bad in listOf(json.replace("sha256:", ""), json.replace("github.com", "example.org"),
            json.replace("uploaded", "deleted")))
            assertNull(latest(bad, "1.0.0", false)!!.asset)
    }

    @Test fun rejectsTruncationTamperingAndOversizedResponses() {
        val asset = latest("[${release("1.1.0")}]", "1.0.0", false)!!.asset!!
        fun copy(value: String) = copyVerified(value.byteInputStream(), ByteArrayOutputStream(), asset) {}
        copy("abc")
        for (bad in listOf("ab", "abd", "abcd")) assertThrows(UpdateError::class.java) { copy(bad) }
    }

    @Test fun productionIdentityAndStrictUpgradeRequired() {
        val version = Version.parse("1.1.0")!!
        fun verify(pkg: String = "com.shawkikjoha.finora", name: String = "1.1.0", code: Long = 8,
            cert: String? = CERT, installed: String? = CERT) = verifyIdentity(pkg, name, code, 7, version, cert, installed)
        verify()
        assertThrows(UpdateError::class.java) { verify(code = 7) }
        assertThrows(UpdateError::class.java) { verify(code = 6) }
        assertThrows(UpdateError::class.java) { verify(pkg = "other") }
        assertThrows(UpdateError::class.java) { verify(name = "2.0.0") }
        assertThrows(UpdateError::class.java) { verify(cert = null) }
        assertThrows(UpdateError::class.java) { verify(cert = "other") }
        assertThrows(UpdateError::class.java) { verify(installed = "debug") }
    }
}
