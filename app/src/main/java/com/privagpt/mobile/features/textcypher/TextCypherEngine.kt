package com.privagpt.mobile.features.textcypher

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin authenticated AES-256-GCM (PBKDF2WithHmacSHA256) message locker
 * plus Morse Code and Hex converters.
 */
object TextCypherEngine {

    private const val MAGIC_PREFIX = "PRIVA1:"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val ITERATIONS = 65_536
    private val random = SecureRandom()

    private val MORSE_MAP = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
        'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
        'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
        'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
        'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---",
        '3' to "...--", '4' to "....-", '5' to ".....", '6' to "-....",
        '7' to "--...", '8' to "---..", '9' to "----."
    )
    private val MORSE_REV = MORSE_MAP.entries.associate { (k, v) -> v to k }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encryptAesGcm(plaintext: String, passphrase: String): Result<String> = runCatching {
        require(plaintext.isNotEmpty()) { "أدخل الرسالة أولاً" }
        require(passphrase.length >= 4) { "كلمة السر يجب أن لا تقل عن 4 أحرف" }

        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveAesKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val combined = ByteArray(SALT_BYTES + IV_BYTES + ct.size)
        System.arraycopy(salt, 0, combined, 0, SALT_BYTES)
        System.arraycopy(iv, 0, combined, SALT_BYTES, IV_BYTES)
        System.arraycopy(ct, 0, combined, SALT_BYTES + IV_BYTES, ct.size)
        MAGIC_PREFIX + Base64.getEncoder().encodeToString(combined)
    }

    fun decryptAesGcm(payload: String, passphrase: String): Result<String> = runCatching {
        val clean = payload.trim()
        require(clean.startsWith(MAGIC_PREFIX)) { "صيغة النص المشفر يجب أن تبدأ بـ $MAGIC_PREFIX" }
        require(passphrase.length >= 4) { "أدخل كلمة السر الصحيحة" }

        val combined = Base64.getDecoder().decode(clean.removePrefix(MAGIC_PREFIX))
        require(combined.size > SALT_BYTES + IV_BYTES + 16) { "بيانات مشفرة غير مكتملة" }

        val salt = combined.copyOfRange(0, SALT_BYTES)
        val iv = combined.copyOfRange(SALT_BYTES, SALT_BYTES + IV_BYTES)
        val ct = combined.copyOfRange(SALT_BYTES + IV_BYTES, combined.size)
        val key = deriveAesKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    fun toMorse(text: String): String = text.uppercase().trim().split(Regex("\\s+")).joinToString(" / ") { word ->
        word.mapNotNull { MORSE_MAP[it] }.joinToString(" ")
    }

    fun fromMorse(morse: String): String = morse.trim().split(Regex("\\s*/\\s*")).joinToString(" ") { word ->
        word.trim().split(Regex("\\s+")).mapNotNull { MORSE_REV[it] }.joinToString("")
    }

    fun toHex(text: String): String =
        text.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }

    fun fromHex(hex: String): Result<String> = runCatching {
        val clean = hex.replace(Regex("\\s+"), "")
        require(clean.length % 2 == 0) { "طول الـ Hex يجب أن يكون زوجياً" }
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        String(bytes, Charsets.UTF_8)
    }
}
