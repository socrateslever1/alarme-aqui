package com.socrateslever.alarmeaqui.home

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Credenciais Tuya guardadas só neste aparelho: Access ID e Secret
 * cifrados com chave AES-GCM do Android Keystore (a chave nunca sai
 * do aparelho). Desconectar apaga tudo. Se o app for transferido
 * para outro aparelho, a chave não vai junto e as credenciais
 * simplesmente deixam de abrir — tratamos como desconectado.
 */
class TuyaCredentialStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(credentials: TuyaCredentials) {
        prefs.edit()
            .putString(KEY_ACCESS_ID, encrypt(credentials.accessId.trim()))
            .putString(KEY_ACCESS_SECRET, encrypt(credentials.accessSecret.trim()))
            .putString(KEY_REGION, credentials.region.id)
            .apply()
    }

    fun load(): TuyaCredentials? {
        val encryptedId = prefs.getString(KEY_ACCESS_ID, null) ?: return null
        val encryptedSecret = prefs.getString(KEY_ACCESS_SECRET, null) ?: return null
        val accessId = decrypt(encryptedId)
        val accessSecret = decrypt(encryptedSecret)
        if (accessId.isNullOrBlank() || accessSecret.isNullOrBlank()) {
            clear()
            return null
        }
        return TuyaCredentials(
            accessId = accessId,
            accessSecret = accessSecret,
            region = TuyaRegion.fromId(prefs.getString(KEY_REGION, null)),
        )
    }

    fun hasCredentials(): Boolean = load() != null

    /** Desconectar: apaga as chaves deste aparelho. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = runCatching {
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv),
        )
        String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val PREFS_NAME = "casa_tuya_credenciais"
        private const val KEY_ALIAS = "alarme_aqui_casa_tuya"
        private const val KEY_ACCESS_ID = "access_id_cifrado"
        private const val KEY_ACCESS_SECRET = "access_secret_cifrado"
        private const val KEY_REGION = "regiao"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
