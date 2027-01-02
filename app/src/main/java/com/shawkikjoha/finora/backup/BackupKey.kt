package com.shawkikjoha.finora.backup

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// The wrapping key stays on this installation. The ZIP itself uses the portable passphrase.
internal class BackupKey(private val alias: String) {
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun wrap(secret: CharArray): String {
        val key = KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val bytes = ByteArray(secret.size * 2)
        try {
            java.nio.ByteBuffer.wrap(bytes).asCharBuffer().put(secret)
            check(cipher.iv.size == 12)
            return Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
        } finally { bytes.fill(0) }
    }

    fun unwrap(value: String): CharArray {
        val data = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, store.getKey(alias, null) as SecretKey, GCMParameterSpec(128, data, 0, 12))
        val bytes = cipher.doFinal(data, 12, data.size - 12)
        return try {
            CharArray(bytes.size / 2).also { java.nio.ByteBuffer.wrap(bytes).asCharBuffer().get(it) }
        } finally { bytes.fill(0) }
    }

    fun remove() = store.deleteEntry(alias)
}
