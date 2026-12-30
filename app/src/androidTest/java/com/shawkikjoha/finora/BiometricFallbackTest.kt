package com.shawkikjoha.finora

import android.app.Application
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.shawkikjoha.finora.lock.*
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

// Simulate the platform boundary without enrolling or altering credentials on a user's device.
class BiometricFallbackTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private class Fake : Credentials {
        var invalid = false
        override fun policy() = Policy(60, true)
        override fun remaining() = 0L
        override fun unlock(pin: CharArray) = pin.contentEquals("438521".toCharArray())
        override fun change(current: CharArray, replacement: CharArray?, policy: Policy?) = false
        override fun biometricCipher(): Cipher {
            if (invalid) throw KeyPermanentlyInvalidatedException()
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(ByteArray(32), "AES"))
            }
        }
    }

    @Test fun cancellationAndEnrollmentChangesRequirePin() = runBlocking {
        withContext(Dispatchers.Main) {
            val fake = Fake()
            val model = LockModel(app, fake)
            try {
                model.resume()
                assertFalse(model.permitOperation())
                val request = CompletableDeferred<Cipher>()
                model.requestBiometric { request.complete(it) }
                val canceled = withTimeout(5000) { request.await() }
                model.biometricError()
                model.biometricResult(canceled)
                assertFalse(model.allowed)
                fake.invalid = true
                model.requestBiometric { fail("Invalidated key reached prompt") }
                withTimeout(5000) { while (model.message == null) delay(10) }
                assertFalse(model.allowed)
                model.submit("438521".toCharArray())
                withTimeout(5000) { while (model.busy) delay(10) }
                assertTrue(model.allowed)
                model.lockNow()
                fake.invalid = false
                val next = CompletableDeferred<Cipher>()
                model.requestBiometric { next.complete(it) }
                val current = withTimeout(5000) { next.await() }
                model.biometricResult(canceled)
                assertFalse(model.allowed)
                model.biometricResult(current)
                assertTrue(model.allowed)
                model.lockNow()
                model.biometricResult(current)
                assertFalse(model.allowed)
            } finally { model.viewModelScope.cancel() }
        }
    }
}
