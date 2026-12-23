package com.example.data.email

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class EmailTokenStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun saveSession(
    accessToken: String,
    emailAddress: String?,
    scopes: List<String>,
  ) {
    val encryptedToken = encrypt(accessToken)
    prefs.edit().apply {
      putString(KEY_ACCESS_TOKEN_ENC, encryptedToken)
      if (!emailAddress.isNullOrBlank()) {
        putString(KEY_EMAIL_ENC, encrypt(emailAddress))
      }
      putString(KEY_SCOPES, scopes.joinToString(" "))
      putLong(KEY_SAVED_AT, System.currentTimeMillis())
      putBoolean(KEY_TOKEN_EXPIRED, false)
      apply()
    }
  }

  fun updateEmail(emailAddress: String) {
    if (emailAddress.isBlank()) return
    prefs.edit().putString(KEY_EMAIL_ENC, encrypt(emailAddress)).apply()
  }

  fun readAccessToken(): String? {
    val encoded = prefs.getString(KEY_ACCESS_TOKEN_ENC, null) ?: return null
    return runCatching { decrypt(encoded) }.getOrNull()?.takeIf { it.isNotBlank() }
  }

  fun readEmail(): String {
    val encoded = prefs.getString(KEY_EMAIL_ENC, null) ?: return ""
    return runCatching { decrypt(encoded) }.getOrDefault("")
  }

  fun readScopes(): List<String> =
    prefs.getString(KEY_SCOPES, "")
      .orEmpty()
      .split(' ')
      .map { it.trim() }
      .filter { it.isNotEmpty() }

  fun markTokenExpired(expired: Boolean = true) {
    prefs.edit().putBoolean(KEY_TOKEN_EXPIRED, expired).apply()
  }

  fun isExpired(): Boolean = prefs.getBoolean(KEY_TOKEN_EXPIRED, false)

  fun hasSession(): Boolean = readAccessToken() != null

  fun clear() {
    prefs.edit().clear().apply()
  }

  private fun encrypt(plaintext: String): String {
    val secretKey = getOrCreateKey()
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, secretKey)
    val iv = cipher.iv
    val cipherBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(1 + iv.size + cipherBytes.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decrypt(encoded: String): String {
    val combined = Base64.decode(encoded, Base64.NO_WRAP)
    require(combined.size > 13) { "Corrupted ciphertext payload." }
    val ivLen = combined[0].toInt() and 0xFF
    require(ivLen in 12..16 && combined.size > 1 + ivLen) { "Invalid IV length." }
    val iv = combined.copyOfRange(1, 1 + ivLen)
    val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
    return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    keyGen.init(spec)
    return keyGen.generateKey()
  }

  companion object {
    private const val PREFS_NAME = "personal_ai_gmail_secure_store"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "personal_ai_gmail_token_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val KEY_ACCESS_TOKEN_ENC = "access_token_enc"
    private const val KEY_EMAIL_ENC = "email_enc"
    private const val KEY_SCOPES = "granted_scopes"
    private const val KEY_SAVED_AT = "saved_at"
    private const val KEY_TOKEN_EXPIRED = "token_expired"
  }
}
