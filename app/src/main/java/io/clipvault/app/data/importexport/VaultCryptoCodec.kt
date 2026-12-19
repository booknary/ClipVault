package io.clipvault.app.data.importexport

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated, compressed encrypted backup format (`.clipvault`).
 * Format:
 *   4 bytes magic: "CLPV"
 *   1 byte version: 1
 *   16 bytes PBKDF2 salt
 *   12 bytes AES-GCM IV
 *   remaining bytes: AES-256-GCM ciphertext of GZIP-compressed ClipVault JSON
 */
object VaultCryptoCodec {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'L'.code.toByte(), 'P'.code.toByte(), 'V'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun encryptJsonToStream(jsonBytes: ByteArray, password: String, output: OutputStream) {
        require(password.length >= 4) { "备份密码至少需要 4 位字符" }

        val compressed = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { it.write(jsonBytes) }
            baos.toByteArray()
        }

        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(compressed)

        DataOutputStream(output).use { dos ->
            dos.write(MAGIC)
            dos.writeByte(FORMAT_VERSION.toInt())
            dos.write(salt)
            dos.write(iv)
            dos.write(ciphertext)
            dos.flush()
        }
    }

    fun decryptStreamToJsonBytes(input: InputStream, password: String): ByteArray {
        val dis = DataInputStream(input)
        val magic = ByteArray(4)
        dis.readFully(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw IllegalArgumentException("不是有效的 ClipVault 加密备份文件 (.clipvault)")
        }
        val version = dis.readByte()
        if (version != FORMAT_VERSION) {
            throw IllegalArgumentException("不支持的加密备份版本: $version")
        }
        val salt = ByteArray(SALT_LEN).also { dis.readFully(it) }
        val iv = ByteArray(IV_LEN).also { dis.readFully(it) }
        val ciphertext = dis.readBytes()

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))

        val compressed = try {
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            throw IllegalArgumentException("解密失败：密码错误或备份文件已损坏", e)
        }

        return GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val encoded = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(encoded, "AES")
    }
}
