package com.protocolcoffi.anuario.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.protocolcoffi.anuario.BuildConfig
import java.security.KeyStore
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra la sesión activa antes de persistirla en `SharedPreferences`.
 *
 * Usa una clave AES-256-GCM **no exportable** generada dentro de **Android Keystore**
 * (StrongBox cuando está disponible, proveedor de Keystore del sistema en los demás casos).
 * Los datos autenticados adicionales (AAD) vinculan la sesión a la app y a su origen.
 */
object TokenVault {

    private const val PREFIX_V2 = "v2:"

    private const val KEY_ALIAS_V1 = "anuario_token_aes"
    private const val KEY_ALIAS_V2 = "anuario_token_aes_v2"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** Datos autenticados que atan el cifrado a la aplicación y al servidor de origen. */
    private fun aadV2(origin: String): ByteArray {
        val purpose = "${BuildConfig.APPLICATION_ID}:keystore:v2"
        return "$purpose|$origin".toByteArray(Charsets.UTF_8)
    }

    /** Abre el almacén de claves de Android. */
    private fun openKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    /** Devuelve la clave guardada con ese alias, si existe. */
    private fun existingKey(alias: String): SecretKey? = openKeyStore().getKey(alias, null) as? SecretKey

    /**
     * Cifra [plain] vinculado a [origin] y devuelve un sobre `v2:<base64(iv||ciphertext)>`,
     * o `null` si el texto está vacío o el Keystore no está disponible.
     */
    fun encrypt(plain: String, origin: String): String? {
        if (plain.isEmpty() || origin.isEmpty()) return null
        val plainBytes = plain.toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKeyV2())
                updateAAD(aadV2(origin))
            }
            val encrypted = cipher.doFinal(plainBytes)
            PREFIX_V2 + Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            Arrays.fill(plainBytes, 0)
        }
    }

    /**
     * Descifra un sobre `v2:` autenticado para [origin], o devuelve `null` si no coincide el origen
     * o la clave no es válida.
     */
    fun decrypt(envelope: String, origin: String): String? {
        if (!envelope.startsWith(PREFIX_V2) || origin.isEmpty()) return null
        return decryptInternal(
            payload = envelope.removePrefix(PREFIX_V2),
            keyProvider = { existingKey(KEY_ALIAS_V2) },
            aad = aadV2(origin)
        )
    }

    /** Elimina del Keystore los alias heredados de credenciales antiguas si siguen presentes. */
    fun deleteLegacyKeys() {
        runCatching {
            val ks = openKeyStore()
            if (ks.containsAlias(KEY_ALIAS_V1)) {
                ks.deleteEntry(KEY_ALIAS_V1)
            }
        }
    }

    /** Descifra el sobre y comprueba su origen; devuelve `null` si algo no coincide. */
    private fun decryptInternal(
        payload: String,
        keyProvider: () -> SecretKey?,
        aad: ByteArray
    ): String? {
        var raw: ByteArray? = null
        var decrypted: ByteArray? = null
        return try {
            val key = keyProvider() ?: return null
            raw = Base64.decode(payload, Base64.NO_WRAP)
            if (raw.size <= IV_BYTES + TAG_BITS / 8) return null
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
                updateAAD(aad)
            }
            decrypted = cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES)
            String(decrypted, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            raw?.let { Arrays.fill(it, 0) }
            decrypted?.let { Arrays.fill(it, 0) }
        }
    }

    /** Recupera la clave de cifrado o la crea, con StrongBox si el dispositivo lo admite. */
    @Synchronized
    private fun secretKeyV2(): SecretKey {
        existingKey(KEY_ALIAS_V2)?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { return generateKey(strongBox = true) }
        }
        return generateKey(strongBox = false)
    }

    /** Genera una clave AES no exportable en Android Keystore. */
    private fun generateKey(strongBox: Boolean): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS_V2,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .apply {
                if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setIsStrongBoxBacked(true)
                }
            }
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
