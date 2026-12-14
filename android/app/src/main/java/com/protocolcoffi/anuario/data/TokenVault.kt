package com.protocolcoffi.anuario.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra el token Bearer antes de escribirlo en `SharedPreferences`.
 *
 * La clave AES-256 se genera dentro de **Android Keystore** con `setUserAuthenticationRequired`
 * desactivado pero **no exportable**: el material criptográfico nunca sale del TEE/StrongBox,
 * así que una copia de las preferencias (backup, root, `adb backup`) no permite descifrar el
 * token en otro dispositivo.
 *
 * Límite honesto: esto protege el token **en reposo** dentro del móvil. Cualquier secreto que
 * se compile en el APK sigue siendo extraíble por quien controle el dispositivo (el cliente
 * necesita la clave para usarlo). La única forma de que un token no sea robable desde la app
 * es no enviarlo nunca al cliente: emitir tokens por usuario y caducarlos.
 */
object TokenVault {

    /** Marca de versión del sobre cifrado; permite migrar el formato sin romper lo guardado. */
    private const val PREFIX = "v1:"

    private const val KEY_ALIAS = "anuario_token_aes"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val keyStore: KeyStore? by lazy {
        runCatching { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }.getOrNull()
    }

    /** `true` si el dispositivo puede cifrar (Keystore disponible y utilizable). */
    val isAvailable: Boolean
        get() = runCatching { secretKey(); true }.getOrDefault(false)

    /**
     * Devuelve el sobre `v1:<base64(iv||ciphertext)>` o `null` si el Keystore falla.
     */
    fun encrypt(plain: String): String? {
        if (plain.isEmpty()) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKey())
            }
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        }.getOrNull()
    }

    /** Descifra un sobre generado por [encrypt]; `null` si está corrupto o es de otro equipo. */
    fun decrypt(envelope: String): String? {
        if (!envelope.startsWith(PREFIX)) return null
        return runCatching {
            val raw = Base64.decode(envelope.removePrefix(PREFIX), Base64.NO_WRAP)
            if (raw.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(
                    Cipher.DECRYPT_MODE,
                    secretKey(),
                    GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES)
                )
            }
            String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Genera la clave la primera vez y la reutiliza el resto de la vida del APK. */
    private fun secretKey(): SecretKey {
        val store = keyStore ?: error("Android Keystore no disponible")
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
