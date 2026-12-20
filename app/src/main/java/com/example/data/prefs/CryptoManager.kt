package com.example.data.prefs

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object CryptoManager {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val KEY_ALIAS = "nico_dlp_cookie_key_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val IV_LENGTH_BYTES = 12
  private const val TAG_LENGTH_BITS = 128

  // KeyStore lookups can be relatively expensive; the SecretKey handle is safe to reuse.
  @Volatile private var cachedSecretKey: SecretKey? = null

  private fun getOrCreateSecretKey(): SecretKey {
    cachedSecretKey?.let { return it }
    synchronized(this) {
      cachedSecretKey?.let { return it }
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
      val key =
        if (existing != null) {
          existing.secretKey
        } else {
          val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
          val spec =
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
              )
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .setKeySize(256)
              .build()
          generator.init(spec)
          generator.generateKey()
        }
      cachedSecretKey = key
      return key
    }
  }

  fun encrypt(plainText: String): String {
    if (plainText.isEmpty()) return ""
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
    val iv = cipher.iv
    val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(iv.size + encrypted.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  fun decrypt(cipherTextBase64: String): String {
    if (cipherTextBase64.isEmpty()) return ""
    return try {
      val combined = Base64.decode(cipherTextBase64, Base64.NO_WRAP)
      if (combined.size <= IV_LENGTH_BYTES) return ""
      val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
      val payload = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
      String(cipher.doFinal(payload), Charsets.UTF_8)
    } catch (_: Exception) {
      ""
    }
  }
}
