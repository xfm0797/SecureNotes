package com.example.securenotes.domain.repository

/**
 * 认证凭据存储端口（领域层定义，data 层实现）。
 *
 * 领域层通过此接口读写密码摘要、失败次数与锁定状态，不再依赖 Android SharedPreferences
 * 或 data.preferences 包下的具体类，从而可纯 JVM 单元测试。
 */
interface CredentialStore {
    var passwordSalt: String?
    var passwordHash: String?
    var failedAttempts: Int
    var lockoutUntil: Long

    /** 连续锁定次数，用于指数退避；成功解锁后归零。 */
    var lockoutLevel: Int

    var biometricToken: String?
    var biometricEnabled: Boolean
    val hasPassword: Boolean

    fun clearBiometric()
    fun clearCredentials()
}
