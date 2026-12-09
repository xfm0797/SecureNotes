package com.example.securenotes.domain.usecase.auth

import com.example.securenotes.domain.repository.CredentialStore
import com.example.securenotes.domain.repository.PasswordHasher

/** 纯 JVM 测试替身：内存实现密码哈希，不需要 Android Keystore。 */
class FakePasswordHasher : PasswordHasher {
    companion object {
        /** 用稳定可逆的「摘要」便于断言：把密码与盐拼成固定串。 */
        fun digest(password: CharArray, saltB64: String): String =
            "hash(${String(password)}|$saltB64)"
    }

    override fun newSaltB64(): String = "TEST_SALT"
    override fun hashPassword(password: CharArray, salt: ByteArray): String =
        digest(password, String(salt))
    override fun hashPasswordWithSaltB64(password: CharArray, saltB64: String): String =
        digest(password, saltB64)
    override fun verifyPassword(password: CharArray, saltB64: String, expectedHashB64: String): Boolean =
        digest(password, saltB64) == expectedHashB64
}

/** 内存 CredentialStore，可注入「当前时间」以测试锁定退避。 */
class FakeCredentialStore(var now: Long = 1_000_000L) : CredentialStore {
    override var passwordSalt: String? = null
    override var passwordHash: String? = null
    override var failedAttempts: Int = 0
    override var lockoutUntil: Long = 0L
    override var lockoutLevel: Int = 0
    override var biometricToken: String? = null
    override var biometricEnabled: Boolean = false
    override val hasPassword: Boolean get() = !passwordHash.isNullOrBlank()
    override fun clearBiometric() { biometricToken = null; biometricEnabled = false }
    override fun clearCredentials() {
        passwordSalt = null; passwordHash = null
        failedAttempts = 0; lockoutUntil = 0L; lockoutLevel = 0
    }
}
