package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.model.DecryptedServerCredentials
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Encrypts sensitive server credentials (Xtream username/password, Stalker MAC,
 * custom Authorization/Cookie headers) using AndroidKeyStore AES-256-GCM before persisting
 * to SQLite. Never stores plaintext credentials in the database.
 */
class SecureCredentialStore(private val context: Context) {

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        if (plain.startsWith(PREFIX)) return plain
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$PREFIX$ivB64:$dataB64"
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(PREFIX)) return stored
        val body = stored.removePrefix(PREFIX)
        val colonIdx = body.indexOf(':')
        if (colonIdx <= 0) return ""
        val iv = Base64.decode(body.substring(0, colonIdx), Base64.NO_WRAP)
        val data = Base64.decode(body.substring(colonIdx + 1), Base64.NO_WRAP)
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    fun encodeHeadersEncrypted(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        val json = JSONObject()
        headers.forEach { (k, v) ->
            val cleanKey = k.trim()
            if (cleanKey.isNotEmpty() && v.isNotBlank()) {
                json.put(cleanKey, v.trim())
            }
        }
        return if (json.length() == 0) "" else encrypt(json.toString())
    }

    fun decodeHeadersEncrypted(stored: String): Map<String, String> {
        if (stored.isBlank()) return emptyMap()
        val rawJson = decrypt(stored)
        if (rawJson.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(rawJson)
            val map = LinkedHashMap<String, String>()
            obj.keys().forEach { key ->
                val value = obj.optString(key, "").trim()
                if (key.isNotBlank() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun decryptCredentials(
        encryptedUsername: String,
        encryptedPassword: String,
        encryptedMac: String,
        encryptedHeadersJson: String,
    ): DecryptedServerCredentials =
        DecryptedServerCredentials(
            username = decrypt(encryptedUsername),
            password = decrypt(encryptedPassword),
            mac = decrypt(encryptedMac),
            headers = decodeHeadersEncrypted(encryptedHeadersJson),
        )

    private fun getOrCreateMasterKey(): SecretKey {
        // Primary path: hardware/OS-backed AndroidKeyStore
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec =
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            gen.init(spec)
            return gen.generateKey()
        }

        // Fallback for JVM/Robolectric unit-test environments without AndroidKeyStore provider
        synchronized(this) {
            val prefs = context.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE)
            val savedB64 = prefs.getString(FALLBACK_KEY, null)
            if (!savedB64.isNullOrBlank()) {
                val raw = Base64.decode(savedB64, Base64.NO_WRAP)
                return SecretKeySpec(raw, "AES")
            }
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            prefs.edit().putString(FALLBACK_KEY, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
            return SecretKeySpec(bytes, "AES")
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "minha_tv_server_secrets_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "ENCv1:"
        private const val FALLBACK_PREFS = "minha_tv_keystore_fallback"
        private const val FALLBACK_KEY = "aes_key"

        fun redactSecrets(text: String): String {
            var out = text
            out = out.replace(Regex("(password=)([^&\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            out = out.replace(Regex("(username=)([^&\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            out = out.replace(Regex("(mac=)([^&;\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            out = out.replace(Regex("(apikey=)([^&\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            out = out.replace(Regex("(api_key=)([^&\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            out = out.replace(
                Regex("((?:realdebrid|alldebrid|premiumize|debridlink|easydebrid|offcloud|putio)=)([^/|&\\s]+)", RegexOption.IGNORE_CASE),
                "$1***",
            )
            out = out.replace(Regex("(Bearer\\s+)([^\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            return out
        }

        fun maskToken(raw: String): String {
            val clean = raw.trim()
            if (clean.length <= 6) return "***"
            return "${clean.take(3)}***${clean.takeLast(3)}"
        }
    }
}
