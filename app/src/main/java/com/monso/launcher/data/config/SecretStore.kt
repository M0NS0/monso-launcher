package com.monso.launcher.data.config

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Claves de la IA, cifradas con una clave del almacén seguro de Android.
 * No salen del móvil salvo hacia el proveedor elegido, y no entran en la copia de la configuración.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val version = MutableStateFlow(0)

    /** Cambia cada vez que se guarda o borra una clave. */
    val changes: StateFlow<Int> = version.asStateFlow()

    fun get(name: String): String? = try {
        val stored = prefs.getString(name, null)
        if (stored == null) {
            null
        } else {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
            String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }

    fun has(name: String): Boolean = !get(name).isNullOrBlank()

    fun set(name: String, value: String?) {
        val clean = value?.trim().orEmpty()
        if (clean.isEmpty()) {
            prefs.edit().remove(name).apply()
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val sealed = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            prefs.edit().putString(name, Base64.encodeToString(iv + sealed, Base64.NO_WRAP)).apply()
        }
        version.value++
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        const val ANTHROPIC = "anthropic_key"
        const val GEMINI = "gemini_key"
        /** La clave con la que Muse entra en el puente (se crea en el móvil). */
        const val BRIDGE_TOKEN = "bridge_token"
        private const val ALIAS = "monso-secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
    }
}
