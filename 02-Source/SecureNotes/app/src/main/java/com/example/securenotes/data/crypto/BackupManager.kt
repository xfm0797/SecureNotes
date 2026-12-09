package com.example.securenotes.data.crypto

import android.util.Base64
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.util.wipe
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 备份编解码器（纯字节流，不含任何 Android 平台 IO）。
 *
 * 文件格式（每行以 \n 分隔，兼容 \r\n）：
 *   line1 = SNBKP/1                 —— 魔数 + 版本号
 *   line2 = Base64(salt)            —— PBKDF2 盐
 *   line3 = Base64(iv + ciphertext + tag)
 *
 * 解密密钥由用户输入的备份口令派生，与应用内笔记密钥无关。
 * 平台读写由 [com.example.securenotes.domain.repository.BackupDataSource] 的实现负责，
 * 因此同一字节流可直接用于云同步。
 */
@Singleton
class BackupManager @Inject constructor(
    private val crypto: CryptoManager
) {
    companion object {
        private const val MAGIC = "SNBKP/1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH = 128
    }

    fun encode(notes: List<Note>, passphrase: CharArray): ByteArray = try {
        val salt = crypto.randomBytes(16)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        val iv = cipher.iv
        val payload = cipher.doFinal(buildJson(notes).toByteArray(Charsets.UTF_8))
        val body = Base64.encodeToString(iv + payload, Base64.NO_WRAP)
        val header = Base64.encodeToString(salt, Base64.NO_WRAP)
        "$MAGIC\n$header\n$body".toByteArray(Charsets.UTF_8)
    } finally {
        passphrase.wipe()
    }

    fun decode(bytes: ByteArray, passphrase: CharArray): List<Note> = try {
        val lines = bytes.toString(Charsets.UTF_8).lines().map { it.trim() }
        require(lines.size >= 3) { "备份文件格式错误" }
        require(lines[0] == MAGIC) { "备份文件版本不受支持" }

        val salt = Base64.decode(lines[1], Base64.NO_WRAP)
        val raw = Base64.decode(lines[2], Base64.NO_WRAP)
        require(raw.size > IV_LENGTH) { "备份文件密文损坏" }

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(TAG_LENGTH, raw.copyOfRange(0, IV_LENGTH))
            )
        }
        val json = String(cipher.doFinal(raw.copyOfRange(IV_LENGTH, raw.size)), Charsets.UTF_8)
        parseJson(json)
    } finally {
        passphrase.wipe()
    }

    private fun buildJson(notes: List<Note>): String = JSONArray().apply {
        notes.forEach { note ->
            put(JSONObject().apply {
                put("title", note.title)
                put("content", note.content)
                put("tag", note.tag)
                put("isEncrypted", note.isEncrypted)
                put("createdAt", note.createdAt)
                put("updatedAt", note.updatedAt)
            })
        }
    }.toString()

    private fun parseJson(json: String): List<Note> {
        val array = JSONArray(json)
        val fallback = System.currentTimeMillis()
        return (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            Note(
                title = obj.optString("title"),
                content = obj.optString("content"),
                tag = obj.optString("tag").ifBlank { null },
                isEncrypted = obj.optBoolean("isEncrypted", true),
                createdAt = obj.optLong("createdAt").takeIf { it > 0 } ?: fallback,
                updatedAt = obj.optLong("updatedAt").takeIf { it > 0 } ?: fallback
            )
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        // 复用 CryptoManager 的 PBKDF2 参数，保证导出/导入一致
        val hash = Base64.decode(crypto.hashPassword(passphrase, salt), Base64.NO_WRAP)
        return SecretKeySpec(hash, "AES")
    }
}
