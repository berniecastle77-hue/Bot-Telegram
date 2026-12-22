package com.example.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive Telegram Bot tokens at rest using Android Keystore AES-256-GCM.
 */
object TokenCipher {
  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEY_ALIAS = "teleforge_token_key_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val TAG_LENGTH_BITS = 128
  private const val IV_LENGTH_BYTES = 12
  private const val PREFIX_ENC = "enc_v1:"

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null)
    if (existing is SecretKey) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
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
    return generator.generateKey()
  }

  fun encrypt(plainToken: String): String {
    val trimmed = plainToken.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith(PREFIX_ENC)) return trimmed

    return try {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
      val iv = cipher.iv
      val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
      val combined = ByteArray(iv.size + ciphertext.size)
      System.arraycopy(iv, 0, combined, 0, iv.size)
      System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
      PREFIX_ENC + Base64.encodeToString(combined, Base64.NO_WRAP)
    } catch (_: Exception) {
      // Never return silently corrupted data; throw so UI surfaces error on real devices.
      throw SecurityException("No se pudo cifrar el token con el almacén seguro de Android.")
    }
  }

  fun decrypt(storedToken: String): String {
    if (storedToken.isBlank()) return ""
    if (!storedToken.startsWith(PREFIX_ENC)) return storedToken

    return try {
      val payload = storedToken.removePrefix(PREFIX_ENC)
      val combined = Base64.decode(payload, Base64.NO_WRAP)
      if (combined.size <= IV_LENGTH_BYTES) return ""
      val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
      val ciphertext = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      val spec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    } catch (_: Exception) {
      ""
    }
  }

  fun mask(plainToken: String): String {
    val clean = plainToken.trim()
    if (clean.isEmpty()) return "Sin token"
    val colonIdx = clean.indexOf(':')
    return if (colonIdx > 0 && clean.length > colonIdx + 6) {
      val botId = clean.substring(0, colonIdx)
      val tail = clean.takeLast(4)
      "$botId:••••••••$tail"
    } else {
      "••••••••" + clean.takeLast(4.coerceAtMost(clean.length))
    }
  }
}
