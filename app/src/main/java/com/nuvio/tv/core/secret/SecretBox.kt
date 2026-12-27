package com.nuvio.tv.core.secret

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seals the keys of debrid services before they are saved, with a key that never leaves the box. [open] also takes a
 * value from before sealing, or from a backup, as it is.
 */
class SecretBox(private val key: () -> SecretKey) {
    // The secure hardware takes some milliseconds each time, and these are read on every change of the settings.
    private val opened = ConcurrentHashMap<String, String>()

    fun seal(plain: String): String {
        if (plain.isBlank() || isSealed(plain)) return plain
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "$PREFIX${encoder.encodeToString(cipher.iv)}.${encoder.encodeToString(body)}".also { opened[it] = plain }
        } catch (error: Exception) {
            // Some boxes have broken secure storage. The app's own storage is private too, and the service still works.
            Log.w(TAG, "Not sealed: ${error.javaClass.simpleName}")
            plain
        }
    }

    /** The value as typed, or empty when this box cannot read it, such as after a move to another one. */
    fun open(stored: String?): String {
        if (stored.isNullOrEmpty() || !isSealed(stored)) return stored.orEmpty()
        opened[stored]?.let { return it }
        return try {
            val (iv, body) = stored.removePrefix(PREFIX).split('.', limit = 2).map(decoder::decode)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(body).toString(Charsets.UTF_8).also { opened[stored] = it }
        } catch (error: Exception) {
            Log.w(TAG, "Not readable: ${error.javaClass.simpleName}")
            ""
        }
    }

    companion object {
        private const val TAG = "SecretBox"
        private const val PREFIX = "sealed1:"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "tv.streamapp.player.debrid.v1"
        private val encoder = Base64.getEncoder()
        private val decoder = Base64.getDecoder()

        fun isSealed(value: String): Boolean = value.startsWith(PREFIX)

        /** The one the app uses; the settings and the backup share it. */
        val device = SecretBox(::deviceKey)

        @Synchronized
        private fun deviceKey(): SecretKey {
            val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build()
                )
                generateKey()
            }
        }
    }
}
