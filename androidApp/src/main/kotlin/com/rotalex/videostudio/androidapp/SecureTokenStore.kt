package com.rotalex.videostudio.androidapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * App-private encrypted storage for the studio token.
 *
 * The token is sealed with an AES-GCM key held in the Android
 * Keystore (hardware-backed where available) and only the
 * `iv:ciphertext` pair (Base64) is written to a file in the app's
 * private storage. The token is never logged and never placed in a
 * URL \u2014 the API client sends it as the `X-Studio-Token` header.
 * No third-party dependency: Keystore + JCA are platform APIs.
 */
class SecureTokenStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, TOKEN_FILE)

    fun save(token: String?) {
        val value = token?.trim()
        if (value.isNullOrEmpty()) {
            clear()
            return
        }
        file.writeText(sealToken(key(), value))
    }

    fun load(): String? {
        if (!file.isFile) return null
        val stored = runCatching { file.readText() }.getOrNull()
        val storeKey = runCatching { key() }.getOrNull()
        return if (stored == null || storeKey == null) {
            null
        } else {
            unsealToken(storeKey, stored)
        }
    }

    fun clear() {
        file.delete()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { entry ->
            return entry.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "video-studio-studio-token"
        const val KEY_BITS = 256
        const val TOKEN_FILE = "studio-token.enc"
    }
}

private const val TOKEN_TRANSFORMATION = "AES/GCM/NoPadding"
private const val TOKEN_GCM_TAG_BITS = 128

/**
 * Seals [token] under [key] as `<base64 iv>:<base64 ciphertext>` —
 * the exact on-disk format of [SecureTokenStore]. Pure JCA, so the
 * round-trip is JVM-testable with any AES key; the Keystore only
 * ever supplies the key on device.
 */
internal fun sealToken(
    key: SecretKey,
    token: String,
): String {
    val cipher = Cipher.getInstance(TOKEN_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val sealed = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
    val encoder = Base64.getEncoder()
    return encoder.encodeToString(cipher.iv) + ":" + encoder.encodeToString(sealed)
}

/**
 * Inverse of [sealToken]. Any malformed or tampered value (missing
 * separator, invalid Base64, wrong key, GCM tag mismatch) reads as
 * null, matching the store's fail-closed load.
 */
internal fun unsealToken(
    key: SecretKey,
    stored: String,
): String? =
    runCatching {
        val parts = stored.trim().split(":", limit = 2)
        require(parts.size == 2) { "corrupt token store" }
        val iv = Base64.getDecoder().decode(parts[0])
        val sealed = Base64.getDecoder().decode(parts[1])
        val cipher = Cipher.getInstance(TOKEN_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TOKEN_GCM_TAG_BITS, iv))
        cipher.doFinal(sealed).toString(Charsets.UTF_8)
    }.getOrNull()
