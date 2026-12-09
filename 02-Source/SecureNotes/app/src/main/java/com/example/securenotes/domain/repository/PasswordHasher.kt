package com.example.securenotes.domain.repository

/**
 * 密码派生与校验端口（领域层定义，data 层 CryptoManager 实现）。
 *
 * 抽象掉 Android Keystore / Base64，使认证用例可在纯 JVM 上测试。
 */
interface PasswordHasher {
    fun newSaltB64(): String
    fun hashPassword(password: CharArray, salt: ByteArray): String
    fun hashPasswordWithSaltB64(password: CharArray, saltB64: String): String
    fun verifyPassword(password: CharArray, saltB64: String, expectedHashB64: String): Boolean
}
