// SPDX-License-Identifier: MIT
package com.ping.app.utils

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException
import javax.crypto.spec.SecretKeySpec

/**
 * Covers the card seal: HKDF matches the RFC, and a tampered card is rejected rather than
 * silently accepted. Key agreement is covered by [PakeTest].
 */
class CryptoUtilsTest {

    private val card = """{"name":"Yash","phone":"+10000000000"}""".toByteArray()

    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun range(
        from: Int,
        to: Int,
    ) = (from..to).map { it.toByte() }.toByteArray()

    // RFC 5869 appendix A.1 and A.2; only the first 32 bytes, since the key uses one block.
    @Test
    fun `hkdf matches rfc 5869 test case 1`() {
        val okm = CryptoUtils.hkdfSha256(ByteArray(22) { 0x0b }, range(0x00, 0x0c), range(0xf0, 0xf9))
        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"), okm)
    }

    @Test
    fun `hkdf matches rfc 5869 test case 2`() {
        val okm = CryptoUtils.hkdfSha256(range(0x00, 0x4f), range(0x60, 0xaf), range(0xb0, 0xff))
        assertArrayEquals(hex("b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c"), okm)
    }

    @Test
    fun `a card round-trips through the sealed blob`() {
        assertArrayEquals(card, CryptoUtils.decrypt(key, CryptoUtils.encrypt(key, card)))
    }

    @Test
    fun `a flipped ciphertext bit is rejected`() {
        val blob = CryptoUtils.encrypt(key, card)
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 0x01).toByte()
        assertThrows(GeneralSecurityException::class.java) { CryptoUtils.decrypt(key, blob) }
    }

    @Test
    fun `a blob shorter than the iv is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            CryptoUtils.decrypt(key, ByteArray(4))
        }
    }

    // RFC 7914 / OpenSSL KAT for PBKDF2-HMAC-SHA256: password, salt, 1 iteration, 32 bytes.
    @Test
    fun `pbkdf2 matches a known vector`() {
        val derived = CryptoUtils.deriveKey("password".toCharArray(), "salt".toByteArray(), 1)
        assertArrayEquals(hex("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"), derived.encoded)
    }

    @Test
    fun `the same passphrase and salt derive the same key, a different salt does not`() {
        val salt = ByteArray(16) { it.toByte() }
        val one = CryptoUtils.deriveKey("correct horse".toCharArray(), salt, 1_000).encoded
        val again = CryptoUtils.deriveKey("correct horse".toCharArray(), salt, 1_000).encoded
        val other = CryptoUtils.deriveKey("correct horse".toCharArray(), salt.reversedArray(), 1_000).encoded
        assertArrayEquals(one, again)
        assertFalse(one.contentEquals(other), "the salt must take part in the derivation")
    }

    @Test
    fun `aad is authenticated, not just carried`() {
        // The swap seals the card with the handshake's transcript as AAD; a different transcript must
        // make the blob unopenable rather than silently decrypt with a mismatched context.
        val blob = CryptoUtils.encrypt(key, card, aad = "swap-a".toByteArray())
        assertArrayEquals(card, CryptoUtils.decrypt(key, blob, aad = "swap-a".toByteArray()))
        assertThrows(GeneralSecurityException::class.java) {
            CryptoUtils.decrypt(key, blob, aad = "swap-b".toByteArray())
        }
    }

    @Test
    fun `every seal gets a fresh iv`() {
        // A repeated IV under one key is the classic GCM break; it must never be the same twice.
        val ivs = (1..64).map { CryptoUtils.encrypt(key, card).copyOf(12).toList() }
        assertEquals(64, ivs.toSet().size, "an IV repeated within 64 seals")
    }

    @Test
    fun `a 32-byte key is all the blob carries`() {
        val blob = CryptoUtils.encrypt(key, ByteArray(0))
        // IV(12) + tag(16) and nothing else: an empty plaintext must not add a body.
        assertEquals(28, blob.size)
    }
}
