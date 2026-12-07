package com.example.data.user

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Offline cryptographic utilities for MonoDo's custom 4-digit AppLock PIN
 * and Security Question + Date of Birth recovery flow.
 */
object PinSecurityHelper {

    val PRESET_SECURITY_QUESTIONS: List<String> = listOf(
        "What city were you born in?",
        "What was your first school's name?",
        "What is your childhood nickname?",
        "What is your favorite book or movie?",
        "What is your mother's maiden name?"
    )

    private val secureRandom = SecureRandom()
    private val WEAK_PINS = setOf(
        "0000", "1111", "2222", "3333", "4444", "5555", "6666", "7777", "8888", "9999",
        "1234", "4321", "0123", "3210", "1122", "2580"
    )

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashSecret(secret: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt::$secret".toByteArray(Charsets.UTF_8)
        val hashed = digest.digest(input)
        return hashed.joinToString("") { "%02x".format(it) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(Charsets.UTF_8)
        val bBytes = b.toByteArray(Charsets.UTF_8)
        if (aBytes.size != bBytes.size) return false
        var diff = 0
        for (i in aBytes.indices) {
            diff = diff or (aBytes[i].toInt() xor bBytes[i].toInt())
        }
        return diff == 0
    }

    fun isValidFourDigitPin(pin: String): Boolean {
        return pin.length == 4 && pin.all { it.isDigit() }
    }

    fun generateRandomFourDigitPin(): String {
        repeat(32) {
            val candidate = String.format(Locale.US, "%04d", secureRandom.nextInt(10_000))
            if (candidate !in WEAK_PINS && candidate.toSet().size >= 3) {
                return candidate
            }
        }
        return String.format(Locale.US, "%04d", 1000 + secureRandom.nextInt(8999))
    }

    fun normalizeRecoveryAnswer(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("\\s+"), " ")
    }

    /**
     * Normalizes date-of-birth strings (e.g. "May 14, 2001", "14/05/2001", "2001-05-14")
     * into a canonical lowercase token for forgiving yet accurate offline matching.
     */
    fun normalizeDobToken(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[,\\s]+"), " ")
    }
}
