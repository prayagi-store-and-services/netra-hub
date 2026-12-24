package com.example.sos

import android.content.Context
import android.util.Log
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Emergency contacts and the on/off switch, kept only on this phone.
 *
 * Sensitive fields (name, dob, age, blood group, contacts) are stored AES-GCM encrypted
 * under a device-only Android Keystore key ("<field>_enc"). New writes enforce secure encryption;
 * if Keystore is unavailable in production, an explicit exception is thrown (no silent plaintext fallback).
 * In unit tests, a test key can be injected via setTestSecretKeyForTesting.
 * Existing DOB is never overwritten by age; both fields are independently preserved.
 */
object SosStore {
    private const val FILE = "sos_prefs"
    private const val KEY_ALIAS = "sos_store_aes_v1"
    private const val TAG = "SosStore"
    private var overrideTestKey: SecretKey? = null

    fun setTestSecretKeyForTesting(key: SecretKey?) {
        overrideTestKey = key
    }

    private fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        if (overrideTestKey != null) return overrideTestKey!!
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val kg = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            kg.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            return kg.generateKey()
        } catch (t: Throwable) {
            throw IllegalStateException("Android Keystore unavailable for secure storage write", t)
        }
    }

    private fun getSecure(c: Context, key: String): String {
        val prefs = p(c)
        prefs.getString(key + "_enc", null)?.let { sealed ->
            return try {
                SosCrypto.open(secretKey(), sealed)
            } catch (e: Exception) {
                Log.e(TAG, "sealed $key unreadable (key lost or value tampered)", e)
                ""
            }
        }
        val legacy = prefs.getString(key, null) ?: return ""
        // One-time migration of a plaintext value written by an older version.
        return try {
            val sealed = SosCrypto.seal(secretKey(), legacy)
            val editor = prefs.edit().putString(key + "_enc", sealed)
            if (editor.commit()) {
                prefs.edit().remove(key).commit()
                legacy
            } else {
                legacy
            }
        } catch (e: Exception) {
            Log.w(TAG, "keystore unavailable during migration of $key", e)
            legacy
        }
    }

    private fun putSecure(c: Context, key: String, v: String) {
        val sealed = SosCrypto.seal(secretKey(), v)
        val prefs = p(c)
        val success = prefs.edit().putString(key + "_enc", sealed).commit()
        if (!success) {
            throw IllegalStateException("Secure storage commit failed for $key")
        }
        prefs.edit().remove(key).apply()
    }

    fun enabled(c: Context) = p(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()
    fun crashAlert(c: Context) = p(c).getBoolean("crash_alert", false)
    fun setCrashAlert(c: Context, v: Boolean) = p(c).edit().putBoolean("crash_alert", v).apply()
    fun contacts(c: Context): List<String> = getSecure(c, "contacts").split(",").filter { it.isNotBlank() }
    fun addContact(c: Context, raw: String): Boolean {
        val n = SosLogic.cleanNumber(raw) ?: return false
        val cur = contacts(c)
        if (n in cur || cur.size >= SosLogic.MAX_CONTACTS) return false
        putSecure(c, "contacts", (cur + n).joinToString(","))
        return true
    }
    fun removeContact(c: Context, n: String) = putSecure(c, "contacts", contacts(c).filter { it != n }.joinToString(","))
    fun name(c: Context) = getSecure(c, "name")
    fun dob(c: Context) = getSecure(c, "dob")
    fun age(c: Context) = getSecure(c, "age")
    fun blood(c: Context) = getSecure(c, "blood")

    fun saveProfile(c: Context, name: String, dob: String, blood: String) {
        putSecure(c, "name", name.trim())
        putSecure(c, "dob", dob.trim())
        putSecure(c, "blood", blood.trim())
    }

    fun saveProfile(c: Context, name: String, dob: String, age: String, blood: String) {
        putSecure(c, "name", name.trim())
        putSecure(c, "dob", dob.trim())
        putSecure(c, "age", age.trim())
        putSecure(c, "blood", blood.trim())
    }

    fun lastTrigger(c: Context) = p(c).getLong("last", 0L)
    fun setLastTrigger(c: Context, t: Long) = p(c).edit().putLong("last", t).apply()
}
