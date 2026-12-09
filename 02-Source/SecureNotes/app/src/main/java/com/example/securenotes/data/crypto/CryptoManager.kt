package com.example.securenotes.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.securenotes.domain.repository.NoteCipher
import com.example.securenotes.domain.repository.PasswordHasher
import com.example.securenotes.domain.util.wipe
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 统一加密中心。
 *
 * - 主密钥：Android Keystore 中不可导出的 AES-256 密钥，用于笔记正文与数据库口令的加解密。
 * - 生物识别密钥：独立 AES-256 密钥，setUserAuthenticationRequired(true)，
 *   只能通过 BiometricPrompt 的 CryptoObject 解锁，用于校验"解锁令牌"。
 * - 用户密码：PBKDF2WithHmacSHA256 派生 256bit 摘要后落库，仅用于身份校验，不直接参与数据加密。
 *
 * 评审修复：
 * 1) 主密钥对象缓存，避免每条笔记都查询一次 Keystore；
 * 2) 所有 GCM 加解密绑定 AAD（上下文隔离），防止不同用途的密文互相替换；
 * 3) IV 在 doFinal 之前显式保存，避免依赖 Cipher 实现细节。
 */
@Singleton
class CryptoManager @Inject constructor() : PasswordHasher, NoteCipher {

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val MASTER_ALIAS = "securenotes_master_key_v1"
        private const val BIOMETRIC_ALIAS = "securenotes_biometric_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH = 128
        // P0-3：OWASP 建议 PBKDF2-HMAC-SHA256 至少 600,000 次迭代。
        // ⚠ 格式不兼容变更：迭代次数改变会让旧版本生成的密码摘要无法通过校验。
        //   当前工程从未发布故无历史数据；若未来已有用户，必须给摘要加版本前缀并双算法校验迁移。
        private const val PBKDF2_ITERATIONS = 600_000
        private const val KEY_SIZE = 256

        /** AAD 上下文：笔记字段 */
        const val CONTEXT_NOTE = "securenotes/aad/note/v1"
        /** AAD 上下文：数据库口令 */
        const val CONTEXT_DB_KEY = "securenotes/aad/db-key/v1"
    }

    private val keyStore: KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    init {
        ensureMasterKey()
    }

    /** 不可导出的 SecretKey 句柄可以安全缓存；真正密钥材料始终留在 Keystore 内。 */
    private val masterKey: SecretKey by lazy {
        (keyStore.getEntry(MASTER_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey
    }

    // ── 密钥管理 ───────────────────────────────────────────────

    private fun ensureMasterKey() {
        if (!keyStore.containsAlias(MASTER_ALIAS)) {
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                .apply { init(masterKeySpec()) }
                .generateKey()
        }
    }

    private fun masterKeySpec() = KeyGenParameterSpec.Builder(
        MASTER_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(KEY_SIZE)
        .setRandomizedEncryptionRequired(true)
        .build()

    /** 生物识别密钥必须在系统认证成功后才能通过 CryptoObject 使用。 */
    fun ensureBiometricKey() {
        if (!keyStore.containsAlias(BIOMETRIC_ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(
                BIOMETRIC_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationValidityDurationSeconds(-1) // 每次使用都必须认证
                .setRandomizedEncryptionRequired(true)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                .apply { init(spec) }
                .generateKey()
        }
    }

    fun hasBiometricKey(): Boolean = keyStore.containsAlias(BIOMETRIC_ALIAS)

    private fun getBiometricKey(): SecretKey =
        (keyStore.getEntry(BIOMETRIC_ALIAS, null) as KeyStore.SecretKeyEntry).secretKey

    // ── 通用 AES-GCM（带 AAD 上下文隔离）────────────────────────

    /** 加密文本，输出 Base64(IV + Ciphertext + Tag)。 */
    override fun encrypt(plainText: String): String = encrypt(plainText, CONTEXT_NOTE)

    fun encrypt(plainText: String, context: String): String {
        val cipher = newCipher(Cipher.ENCRYPT_MODE, masterKey, iv = null, aad = context)
        val iv = cipher.iv
        val payload = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        return joinIvAndCipher(iv, payload)
    }

    /** 解密由 [encrypt] 产生的字符串；context 必须与加密时一致。 */
    override fun decrypt(encoded: String): String = decrypt(encoded, CONTEXT_NOTE)

    fun decrypt(encoded: String, context: String): String {
        val (iv, payload) = splitIvAndCipher(encoded)
        val cipher = newCipher(Cipher.DECRYPT_MODE, masterKey, iv, context)
        return String(cipher.doFinal(payload), StandardCharsets.UTF_8)
    }

    fun encryptBytes(data: ByteArray, context: String = CONTEXT_DB_KEY): String {
        val cipher = newCipher(Cipher.ENCRYPT_MODE, masterKey, iv = null, aad = context)
        val iv = cipher.iv
        return joinIvAndCipher(iv, cipher.doFinal(data))
    }

    fun decryptBytes(encoded: String, context: String = CONTEXT_DB_KEY): ByteArray {
        val (iv, payload) = splitIvAndCipher(encoded)
        val cipher = newCipher(Cipher.DECRYPT_MODE, masterKey, iv, context)
        return cipher.doFinal(payload)
    }

    private fun newCipher(mode: Int, key: SecretKey, iv: ByteArray?, aad: String): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        if (iv == null) {
            cipher.init(mode, key)
        } else {
            cipher.init(mode, key, GCMParameterSpec(TAG_LENGTH, iv))
        }
        // GCM 的 AAD 不进入密文，但参与认证标签计算：不同用途的密文不可互换。
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        return cipher
    }

    // ── 生物识别相关 ───────────────────────────────────────────

    /** 交给 BiometricPrompt.CryptoObject 的加密 Cipher。 */
    fun biometricCipherForEncrypt(): Cipher {
        ensureBiometricKey()
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, getBiometricKey()) }
    }

    /** 交给 BiometricPrompt.CryptoObject 的解密 Cipher，IV 来自令牌本身。 */
    fun biometricCipherForDecrypt(encodedToken: String): Cipher {
        ensureBiometricKey()
        val (iv, _) = splitIvAndCipher(encodedToken)
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, getBiometricKey(), GCMParameterSpec(TAG_LENGTH, iv))
        }
    }

    /** 认证成功后调用，plainText 通常为领域层 AuthConstants.UNLOCK_TOKEN。 */
    fun encodeWithCipher(cipher: Cipher, plainText: String): String {
        val iv = cipher.iv
        return joinIvAndCipher(iv, cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8)))
    }

    /** 认证成功后调用，cipher 必须已由 [biometricCipherForDecrypt] 初始化。 */
    fun decodeWithCipher(cipher: Cipher, encoded: String): String {
        val (_, payload) = splitIvAndCipher(encoded)
        return String(cipher.doFinal(payload), StandardCharsets.UTF_8)
    }

    // ── 密码派生与校验 ─────────────────────────────────────────

    fun randomBytes(size: Int = 32): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }

    override fun hashPassword(password: CharArray, salt: ByteArray): String {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, KEY_SIZE)
        return try {
            factory.generateSecret(spec).encoded.toBase64()
        } finally {
            spec.clearPassword()
        }
    }

    override fun verifyPassword(password: CharArray, saltB64: String, expectedHashB64: String): Boolean {
        val salt = saltB64.fromBase64()
        val actual = hashPassword(password, salt)
        return MessageDigest.isEqual(
            actual.toByteArray(StandardCharsets.UTF_8),
            expectedHashB64.toByteArray(StandardCharsets.UTF_8)
        )
    }

    /** 供领域层使用的 Base64 形式盐值，避免领域层依赖 Android SDK。 */
    override fun newSaltB64(): String = randomBytes(16).toBase64()

    /** 供领域层使用：以 Base64 盐值派生密码摘要。 */
    override fun hashPasswordWithSaltB64(password: CharArray, saltB64: String): String =
        hashPassword(password, saltB64.fromBase64())

    // ── 内部工具 ───────────────────────────────────────────────

    private fun joinIvAndCipher(iv: ByteArray, cipherText: ByteArray): String =
        (iv + cipherText).toBase64()

    private fun splitIvAndCipher(encoded: String): Pair<ByteArray, ByteArray> {
        val raw = encoded.fromBase64()
        require(raw.size > IV_LENGTH) { "密文长度非法" }
        return raw.copyOfRange(0, IV_LENGTH) to raw.copyOfRange(IV_LENGTH, raw.size)
    }

    private fun ByteArray.toBase64(): String = Base64.encodeToString(this, Base64.NO_WRAP)
    private fun String.fromBase64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)
}
