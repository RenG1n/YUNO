// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Device-local encrypted storage for imported proxy credentials.
 * The AES key is generated in Android Keystore and is never exported.
 */
class ProxyConfigStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<ProxyConfig> {
        val encrypted = preferences.getString(KEY_CONFIGS, null) ?: return emptyList()
        return runCatching {
            val plaintext = decrypt(encrypted)
            val array = JSONArray(plaintext)
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).toConfig())
                }
            }
        }.getOrElse { emptyList() }
    }

    /** True when encrypted profiles exist but cannot be decrypted with this device's Keystore key. */
    fun hasUnreadableStoredProfiles(): Boolean {
        val encrypted = preferences.getString(KEY_CONFIGS, null) ?: return false
        return runCatching { decode(encrypted) }.isFailure
    }

    @Synchronized
    fun saveImported(configs: List<ProxyConfig>): Int {
        if (configs.isEmpty()) return 0
        // Never interpret an unreadable encrypted vault as an empty vault:
        // doing so would overwrite profiles after a Keystore restore/key loss.
        val existingBlob = preferences.getString(KEY_CONFIGS, null)
        val existing = if (existingBlob == null) emptyList() else {
            runCatching { decode(existingBlob) }.getOrElse { failure ->
                throw IllegalStateException(
                    "Не удалось расшифровать сохранённые серверы. Импорт отменён, старые данные не изменены.",
                    failure
                )
            }
        }
        val merged = mergeImportedConfigs(existing, configs)
        val payload = JSONArray().apply {
            merged.forEach { put(it.toJson()) }
        }.toString()
        preferences.edit().putString(KEY_CONFIGS, encrypt(payload)).apply()
        return merged.size
    }

    @Synchronized
    fun remove(id: String) {
        val existingBlob = preferences.getString(KEY_CONFIGS, null) ?: return
        val existing = runCatching { decode(existingBlob) }.getOrElse { failure ->
            throw IllegalStateException(
                "Не удалось расшифровать сохранённые серверы. Удаление отменено, данные сохранены.",
                failure
            )
        }
        save(existing.filterNot { it.id == id })
    }

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_CONFIGS).apply()
    }

    private fun save(configs: List<ProxyConfig>) {
        val payload = JSONArray().apply { configs.forEach { put(it.toJson()) } }.toString()
        preferences.edit().putString(KEY_CONFIGS, encrypt(payload)).apply()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + ciphertext
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val combined = Base64.decode(value, Base64.NO_WRAP)
        require(combined.size > IV_LENGTH) { "Invalid encrypted proxy store" }
        val iv = combined.copyOfRange(0, IV_LENGTH)
        val ciphertext = combined.copyOfRange(IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun decode(encrypted: String): List<ProxyConfig> {
        val array = JSONArray(decrypt(encrypted))
        return buildList {
            for (index in 0 until array.length()) {
                add(array.getJSONObject(index).toConfig())
            }
        }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun ProxyConfig.toJson() = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("protocol", protocol.name)
        put("server", server)
        put("port", port)
        put("username", username)
        put("password", password)
        put("method", method)
        put("parameters", JSONObject(parameters))
        put("rawConfig", rawConfig)
    }

    private fun JSONObject.toConfig(): ProxyConfig {
        val parameterJson = optJSONObject("parameters") ?: JSONObject()
        val parameters = buildMap {
            parameterJson.keys().forEach { key -> put(key, parameterJson.optString(key)) }
        }
        return ProxyConfig(
            id = getString("id"),
            name = getString("name"),
            protocol = ProxyProtocol.valueOf(getString("protocol")),
            server = getString("server"),
            port = getInt("port"),
            username = optNullableString("username"),
            password = optNullableString("password"),
            method = optNullableString("method"),
            parameters = parameters,
            rawConfig = getString("rawConfig")
        )
    }

    private fun JSONObject.optNullableString(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    private companion object {
        const val PREFERENCES = "yuno_proxy_vault"
        const val KEY_CONFIGS = "encrypted_configs"
        const val KEY_ALIAS = "app.yuno.proxy.configs.aes"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}


/**
 * Merge imported profiles by stable ID. A newly imported profile replaces an
 * older copy with the same ID so refreshed credentials and endpoint settings
 * are not silently ignored.
 */
internal fun mergeImportedConfigs(
    existing: List<ProxyConfig>,
    imported: List<ProxyConfig>
): List<ProxyConfig> = LinkedHashMap<String, ProxyConfig>().apply {
    existing.forEach { put(it.id, it) }
    imported.forEach { put(it.id, it) }
}.values.toList()
