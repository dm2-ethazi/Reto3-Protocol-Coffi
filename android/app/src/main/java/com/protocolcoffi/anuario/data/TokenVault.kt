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
 * Cifra el token de acceso antes de persistirlo en `SharedPreferences`.
 *
 * Usa una clave AES-256-GCM **no exportable** generada dentro de **Android Keystore**
 * (StrongBox hardware cuando el dispositivo dispone de chip de seguridad dedicado, con
 * respaldo automático al TEE del sistema) y datos autenticados adicionales (AAD) vinculados
 * al identificador de la aplicación.
 */
object TokenVault {

    private const val PREFIX_V1 = "v1:"
    private const val PREFIX_V2 = "v2:"

    private const val KEY_ALIAS_V1 = "anuario_token_aes"
    private const val KEY_ALIAS_V2 = "anuario_token_aes_v2"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val aadV2: ByteArray by lazy {
        "${BuildConfig.APPLICATION_ID}:keystore:v2".toByteArray(Charsets.UTF_8)
    }

    private val keyStore: KeyStore? by lazy {
        runCatching { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }.getOrNull()
    }

    val isAvailable: Boolean
        get() = runCatching { secretKeyV2(); true }.getOrDefault(false)

    /** Devuelve `v2:<base64(iv||ciphertext)>` o `null` si el Keystore no está disponible. */
    fun encrypt(plain: String): String? {
        if (plain.isEmpty()) return null
        val plainBytes = plain.toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKeyV2())
                updateAAD(aadV2)
            }
            val encrypted = cipher.doFinal(plainBytes)
            PREFIX_V2 + Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            Arrays.fill(plainBytes, 0)
        }
    }

    /** Descifra sobres `v2:` (y `v1:` heredados para migración transparente). */
    fun decrypt(envelope: String): String? {
        return when {
            envelope.startsWith(PREFIX_V2) -> decryptInternal(
                payload = envelope.removePrefix(PREFIX_V2),
                keyProvider = ::secretKeyV2,
                aad = aadV2
            )
            envelope.startsWith(PREFIX_V1) -> decryptInternal(
                payload = envelope.removePrefix(PREFIX_V1),
                keyProvider = ::existingKeyV1,
                aad = null
            )
            else -> null
        }
    }

    internal fun needsUpgrade(envelope: String): Boolean = envelope.startsWith(PREFIX_V1)

    private fun decryptInternal(
        payload: String,
        keyProvider: () -> SecretKey?,
        aad: ByteArray?
    ): String? {
        var raw: ByteArray? = null
        var decrypted: ByteArray? = null
        return try {
            val key = keyProvider() ?: return null
            raw = Base64.decode(payload, Base64.NO_WRAP)
            if (raw.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
                if (aad != null) updateAAD(aad)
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

    private fun existingKeyV1(): SecretKey? {
        val store = keyStore ?: return null
        return (store.getEntry(KEY_ALIAS_V1, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    @Synchronized
    private fun secretKeyV2(): SecretKey {
        val store = keyStore ?: error("Android Keystore no disponible")
        (store.getEntry(KEY_ALIAS_V2, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { return generateKey(strongBox = true) }
        }
        return generateKey(strongBox = false)
    }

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
