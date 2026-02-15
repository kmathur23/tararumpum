package com.tararumpum.mobile.util

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object SecurityUtils {
    private const val pbkdf2Prefix = "pbkdf2"
    private const val pbkdf2Iterations = 120_000
    private const val pbkdf2KeyLengthBits = 256

    fun randomSaltHex(size: Int = 16): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { b -> "%02x".format(b) }
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(b) }
    }

    // Legacy SHA-256 hash format kept for backward compatibility.
    fun passwordHash(password: String, saltHex: String): String = sha256Hex("$saltHex::$password")

    fun createPasswordHash(password: String): String {
        val saltHex = randomSaltHex(16)
        val hashHex = pbkdf2Hex(password, saltHex, pbkdf2Iterations)
        return "$pbkdf2Prefix$$pbkdf2Iterations$$saltHex$$hashHex"
    }

    fun isLegacyHash(storedHash: String): Boolean = !storedHash.startsWith("$pbkdf2Prefix$")

    fun verifyPassword(password: String, storedHash: String, legacySalt: String = ""): Boolean {
        if (storedHash.startsWith("$pbkdf2Prefix$")) {
            val parts = storedHash.split("$")
            if (parts.size != 4) {
                return false
            }
            val iterations = parts[1].toIntOrNull() ?: return false
            val saltHex = parts[2]
            val expectedHex = parts[3]
            val computed = pbkdf2Hex(password, saltHex, iterations)
            return MessageDigest.isEqual(
                computed.toByteArray(Charsets.UTF_8),
                expectedHex.toByteArray(Charsets.UTF_8),
            )
        }
        if (legacySalt.isBlank()) {
            return false
        }
        val computed = passwordHash(password, legacySalt)
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8),
        )
    }

    private fun pbkdf2Hex(password: String, saltHex: String, iterations: Int): String {
        val saltBytes = hexToBytes(saltHex)
        val spec = PBEKeySpec(password.toCharArray(), saltBytes, iterations, pbkdf2KeyLengthBits)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val key = factory.generateSecret(spec).encoded
        return key.joinToString("") { b -> "%02x".format(b) }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        if (clean.length % 2 != 0) {
            throw IllegalArgumentException("Invalid hex length.")
        }
        val out = ByteArray(clean.length / 2)
        var i = 0
        while (i < clean.length) {
            val value = clean.substring(i, i + 2).toInt(16)
            out[i / 2] = value.toByte()
            i += 2
        }
        return out
    }
}
