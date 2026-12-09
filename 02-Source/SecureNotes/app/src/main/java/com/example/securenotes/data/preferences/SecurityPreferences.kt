package com.example.securenotes.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.securenotes.domain.repository.CredentialStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 安全设置与认证状态持久化。敏感值均以密文或摘要形式存储。
 *
 * 评审修复：所有写入使用 commit=true 同步落盘。apply() 是异步写，
 * 用户刚设完密码就被系统杀进程时可能丢失摘要，导致再次启动误判为"首次使用"。
 */
@Singleton
class SecurityPreferences @Inject constructor(
    @ApplicationContext context: Context
) : CredentialStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("secure_notes_security", Context.MODE_PRIVATE)

    override var passwordSalt: String?
        get() = prefs.getString(KEY_SALT, null)
        set(value) = prefs.edit(commit = true) { putString(KEY_SALT, value) }

    override var passwordHash: String?
        get() = prefs.getString(KEY_HASH, null)
        set(value) = prefs.edit(commit = true) { putString(KEY_HASH, value) }

    /** 已加密的数据库口令（由主密钥加密后转 Base64）。 */
    var encryptedDatabasePassphrase: String?
        get() = prefs.getString(KEY_DB_PASSPHRASE, null)
        set(value) = prefs.edit(commit = true) { putString(KEY_DB_PASSPHRASE, value) }

    /** 已加密的生物识别解锁令牌。 */
    override var biometricToken: String?
        get() = prefs.getString(KEY_BIOMETRIC_TOKEN, null)
        set(value) = prefs.edit(commit = true) { putString(KEY_BIOMETRIC_TOKEN, value) }

    override var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_BIOMETRIC_ENABLED, value) }

    var autoLockSeconds: Long
        get() = prefs.getLong(KEY_AUTO_LOCK, 60L)
        set(value) = prefs.edit(commit = true) { putLong(KEY_AUTO_LOCK, value) }

    override var failedAttempts: Int
        get() = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        set(value) = prefs.edit(commit = true) { putInt(KEY_FAILED_ATTEMPTS, value) }

    override var lockoutUntil: Long
        get() = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        set(value) = prefs.edit(commit = true) { putLong(KEY_LOCKOUT_UNTIL, value) }

    override var lockoutLevel: Int
        get() = prefs.getInt(KEY_LOCKOUT_LEVEL, 0)
        set(value) = prefs.edit(commit = true) { putInt(KEY_LOCKOUT_LEVEL, value) }

    override val hasPassword: Boolean get() = !passwordHash.isNullOrBlank()

    override fun clearCredentials() {
        prefs.edit(commit = true) {
            remove(KEY_SALT)
            remove(KEY_HASH)
            remove(KEY_FAILED_ATTEMPTS)
            remove(KEY_LOCKOUT_UNTIL)
            remove(KEY_LOCKOUT_LEVEL)
        }
    }

    override fun clearBiometric() {
        prefs.edit(commit = true) {
            remove(KEY_BIOMETRIC_TOKEN)
            putBoolean(KEY_BIOMETRIC_ENABLED, false)
        }
    }

    private companion object {
        const val KEY_SALT = "password_salt"
        const val KEY_HASH = "password_hash"
        const val KEY_DB_PASSPHRASE = "db_passphrase_encrypted"
        const val KEY_BIOMETRIC_TOKEN = "biometric_token"
        const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        const val KEY_AUTO_LOCK = "auto_lock_seconds"
        const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        const val KEY_LOCKOUT_UNTIL = "lockout_until"
        const val KEY_LOCKOUT_LEVEL = "lockout_level"
    }
}
