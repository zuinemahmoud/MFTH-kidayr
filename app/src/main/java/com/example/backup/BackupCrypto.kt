package com.example.backup

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated AES-256-GCM encryption for local backups using a user-provided
 * passphrase derived via PBKDF2WithHmacSHA256. No keys or passphrases are ever
 * stored on disk or logged.
 */
object BackupCrypto {
    const val FORMAT_MARKER = "memo-encrypted-backup"
    private const val ENVELOPE_VERSION = 1
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val DEFAULT_ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun isEncryptedEnvelope(raw: String): Boolean {
        val trimmed = raw.trimStart()
        if (!trimmed.startsWith("{")) return false
        return runCatching {
            JSONObject(trimmed).optString("format") == FORMAT_MARKER
        }.getOrDefault(false)
    }

    fun encrypt(plainJson: String, passphrase: String, iterations: Int = DEFAULT_ITERATIONS): String {
        require(passphrase.length >= 6) { "Le mot de passe doit contenir au moins 6 caractères." }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(rng::nextBytes)
        val iv = ByteArray(IV_BYTES).also(rng::nextBytes)
        val key = deriveKey(passphrase, salt, iterations)

        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        val encoder = Base64.getEncoder()
        return JSONObject()
            .put("format", FORMAT_MARKER)
            .put("version", ENVELOPE_VERSION)
            .put("cipher", CIPHER_TRANSFORMATION)
            .put("kdf", KDF_ALGORITHM)
            .put("iterations", iterations)
            .put("salt", encoder.encodeToString(salt))
            .put("iv", encoder.encodeToString(iv))
            .put("ciphertext", encoder.encodeToString(ciphertext))
            .toString(2)
    }

    fun decrypt(envelopeRaw: String, passphrase: String): Result<String> = runCatching {
        val env = JSONObject(envelopeRaw)
        require(env.optString("format") == FORMAT_MARKER) { "Format de sauvegarde chiffrée inconnu." }
        val iterations = env.optInt("iterations", DEFAULT_ITERATIONS).coerceIn(10_000, 600_000)
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(env.getString("salt"))
        val iv = decoder.decode(env.getString("iv"))
        val ciphertext = decoder.decode(env.getString("ciphertext"))
        val key = deriveKey(passphrase, salt, iterations)

        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = try {
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            throw SecurityException("Mot de passe incorrect ou fichier altéré.")
        }
        String(plainBytes, Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            return SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
