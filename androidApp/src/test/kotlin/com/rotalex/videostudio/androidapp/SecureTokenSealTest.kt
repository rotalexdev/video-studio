package com.rotalex.videostudio.androidapp

import org.junit.jupiter.api.Test
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecureTokenSealTest {
    private fun aesKey(): SecretKey {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return generator.generateKey()
    }

    @Test
    fun `sealed token round-trips under the same key`() {
        val key = aesKey()
        val sealed = sealToken(key, "tökén-con-ñ-123")

        assertEquals("tökén-con-ñ-123", unsealToken(key, sealed))
        assertEquals(1, sealed.count { it == ':' })
    }

    @Test
    fun `each seal uses a fresh iv`() {
        val key = aesKey()

        val first = sealToken(key, "mismo-token")
        val second = sealToken(key, "mismo-token")

        assertNotEquals(first, second)
        assertEquals("mismo-token", unsealToken(key, first))
        assertEquals("mismo-token", unsealToken(key, second))
    }

    @Test
    fun `wrong key reads as null`() {
        val sealed = sealToken(aesKey(), "secreto")

        assertNull(unsealToken(aesKey(), sealed))
    }

    @Test
    fun `tampered ciphertext reads as null`() {
        val key = aesKey()
        val sealed = sealToken(key, "secreto")
        val parts = sealed.split(":", limit = 2)
        val bytes = Base64.getDecoder().decode(parts[1])
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        val encoder = Base64.getEncoder()
        val tampered = parts[0] + ":" + encoder.encodeToString(bytes)

        assertNull(unsealToken(key, tampered))
    }

    @Test
    fun `malformed stored values read as null`() {
        val key = aesKey()

        assertNull(unsealToken(key, ""))
        assertNull(unsealToken(key, "sin-separador"))
        assertNull(unsealToken(key, ":"))
        assertNull(unsealToken(key, "a:b:c"))
        assertNull(unsealToken(key, "%%%:%%%"))
    }

    @Test
    fun `surrounding whitespace in the stored value is tolerated`() {
        val key = aesKey()
        val sealed = sealToken(key, "secreto")

        assertEquals("secreto", unsealToken(key, "  $sealed\n"))
        assertTrue(sealed.contains(":"))
    }
}
