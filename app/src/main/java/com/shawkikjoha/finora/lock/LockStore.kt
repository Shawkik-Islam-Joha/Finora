package com.shawkikjoha.finora.lock

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal val timeouts = listOf(0, 60, 300, 900)

internal data class Policy(val seconds: Int = 60, val biometric: Boolean = false)
internal data class Attempts(val failures: Int = 0, val until: Long = 0, val boot: Int = 0) {
    fun failed(now: Long, currentBoot: Int): Attempts {
        val count = (failures + 1).coerceAtMost(10)
        val wait = if (count < 5) 0L else (30000L shl (count - 5)).coerceAtMost(900000L)
        return Attempts(count, now + wait, currentBoot)
    }
    fun remaining(now: Long, currentBoot: Int): Long {
        // A reboot restarts the current penalty. Wall-clock changes cannot shorten it.
        val deadline = if (boot == currentBoot) until else copy(failures = failures - 1).failed(0, currentBoot).until
        return (deadline - now).coerceAtLeast(0)
    }
}

private data class Record(
    val salt: ByteArray, val verifier: ByteArray, val policy: Policy, val attempts: Attempts = Attempts(),
)

internal interface Credentials {
    fun policy(): Policy?
    fun remaining(): Long
    fun unlock(pin: CharArray): Boolean
    fun change(current: CharArray, replacement: CharArray?, policy: Policy?): Boolean
    fun biometricCipher(): Cipher
}

internal class LockStore(context: Context, name: String = "finora-lock") : Credentials {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    private val pinKey = "$name.pin"
    private val bioKey = "$name.biometric"
    private val keys by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun read(): Record? {
        val input = try { file.openRead() } catch (e: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw e
            return null
        }
        return DataInputStream(input).use {
            check(it.readInt() == 1)
            val salt = ByteArray(16).also(it::readFully)
            val proof = ByteArray(32).also(it::readFully)
            val policy = Policy(it.readInt(), it.readBoolean())
            val attempts = Attempts(it.readInt(), it.readLong(), it.readInt())
            check(policy.seconds in timeouts && attempts.failures in 0..10 && it.read() == -1)
            Record(salt, proof, policy, attempts)
        }
    }

    private fun write(record: Record) {
        val stream = file.startWrite()
        try {
            with(DataOutputStream(stream)) {
                writeInt(1)
                write(record.salt)
                write(record.verifier)
                writeInt(record.policy.seconds)
                writeBoolean(record.policy.biometric)
                writeInt(record.attempts.failures)
                writeLong(record.attempts.until)
                writeInt(record.attempts.boot)
                flush()
            }
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        val saved = checkNotNull(read())
        check(saved.policy == record.policy && saved.attempts == record.attempts &&
            saved.salt.contentEquals(record.salt) && saved.verifier.contentEquals(record.verifier))
    }

    private fun proof(pin: CharArray, salt: ByteArray): ByteArray {
        require(pin.size == 6 && pin.all { it in '0'..'9' })
        val spec = PBEKeySpec(pin, salt, 120000, 256)
        val derived = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
        return try {
            Mac.getInstance("HmacSHA256").run {
                init(keys.getKey(pinKey, null) as SecretKey)
                doFinal(derived)
            }
        } finally { derived.fill(0) }
    }

    @Synchronized override fun policy() = read()?.policy
    @Synchronized override fun remaining() = read()?.attempts?.remaining(SystemClock.elapsedRealtime(), boot) ?: 0L

    private fun verify(record: Record, pin: CharArray): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (record.attempts.remaining(now, boot) > 0) return false
        // Charge before checking so process termination cannot erase an attempt.
        write(record.copy(attempts = record.attempts.failed(now, boot)))
        if (!MessageDigest.isEqual(record.verifier, proof(pin, record.salt))) return false
        write(record.copy(attempts = Attempts()))
        return true
    }

    @Synchronized override fun unlock(pin: CharArray) = verify(checkNotNull(read()), pin)

    @Synchronized override fun change(current: CharArray, replacement: CharArray?, policy: Policy?): Boolean {
        val old = read()
        if (old != null && !verify(old, current)) return false
        if (policy == null) {
            require(old != null)
            file.delete()
            check(read() == null)
            runCatching { keys.deleteEntry(pinKey) }
            runCatching { keys.deleteEntry(bioKey) }
            return true
        }
        require(policy.seconds in timeouts)
        if (old == null) {
            require(replacement != null)
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(pinKey, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
                generateKey()
            }
        }
        val updated = if (replacement != null) {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            Record(salt, proof(replacement, salt), policy)
        } else checkNotNull(old).copy(policy = policy, attempts = Attempts())
        if (policy.biometric) {
            val builder = KeyGenParameterSpec.Builder(bioKey, KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= 30) builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
                init(builder.build())
                generateKey()
            }
        }
        write(updated)
        if (!policy.biometric) runCatching { keys.deleteEntry(bioKey) }
        return true
    }

    @Synchronized override fun biometricCipher(): Cipher {
        check(read()?.policy?.biometric == true)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keys.getKey(bioKey, null) as SecretKey)
        }
    }
}
