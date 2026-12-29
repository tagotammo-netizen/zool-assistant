package org.jarvis.assistant

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** API keys, encrypted with a key that never leaves the phone's own key store: a copy of the settings file is no use to anyone. */
object Secrets {
    private const val MARK = "enc1:"
    private const val ALIAS = "zol_keys"
    val NAMES = listOf("gemini_key", "ai_key")

    private fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun master(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    /** The key as it was typed; "" when there is none, or when it was encrypted on another phone. */
    @Synchronized
    fun get(c: Context, name: String): String {
        val v = prefs(c).getString(name, "").orEmpty()
        if (!v.startsWith(MARK)) return v
        return try {
            val raw = Base64.decode(v.removePrefix(MARK), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, raw, 0, 12)) }
            String(cipher.doFinal(raw, 12, raw.size - 12))
        } catch (_: Exception) { "" }
    }

    /** What to store for [plain]. A phone whose key store fails keeps it as before: a working key matters more. */
    @Synchronized
    fun seal(plain: String): String {
        if (plain.isEmpty() || plain.startsWith(MARK)) return plain
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, master()) }
            MARK + Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
        } catch (_: Exception) { plain }
    }

    /** Keys saved by earlier versions are encrypted once. */
    fun sealOld(c: Context) {
        for (n in NAMES) {
            val v = prefs(c).getString(n, "").orEmpty()
            if (v.isNotEmpty() && !v.startsWith(MARK)) prefs(c).edit().putString(n, seal(v)).apply()
        }
    }
}
