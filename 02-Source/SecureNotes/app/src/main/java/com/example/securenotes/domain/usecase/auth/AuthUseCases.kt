package com.example.securenotes.domain.usecase.auth

import com.example.securenotes.domain.model.AuthConstants
import com.example.securenotes.domain.repository.AuthClock
import com.example.securenotes.domain.repository.CredentialStore
import com.example.securenotes.domain.repository.PasswordHasher
import com.example.securenotes.domain.session.SessionManager
import com.example.securenotes.domain.util.wipe
import javax.inject.Inject

/**
 * 密码策略单一来源，避免 UI 校验与用例校验不一致。
 *
 * P0-3：最低 6 位、最高 12 位，支持字母与数字组合，提升暴力破解成本。
 */
object PasswordPolicy {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 12
    const val BACKUP_MIN_LENGTH = 6

    fun isValidPassword(value: String): Boolean =
        value.length in MIN_LENGTH..MAX_LENGTH && value.all { it.isLetterOrDigit() }

    /** 兼容旧调用名；语义已升级为「字母或数字」。 */
    fun isValidPin(value: String): Boolean = isValidPassword(value)
}

sealed interface PasswordResult {
    data object Success : PasswordResult
    data object NoPassword : PasswordResult
    data class Failure(val remaining: Int) : PasswordResult
    data class Locked(val remainingMillis: Long) : PasswordResult
}

class HasPasswordUseCase @Inject constructor(
    private val prefs: CredentialStore
) {
    operator fun invoke(): Boolean = prefs.hasPassword
}

class SetupPasswordUseCase @Inject constructor(
    private val hasher: PasswordHasher,
    private val prefs: CredentialStore
) {
    operator fun invoke(password: CharArray): Result<Unit> = runCatching {
        try {
            require(password.size in PasswordPolicy.MIN_LENGTH..PasswordPolicy.MAX_LENGTH) {
                "密码长度需为 ${PasswordPolicy.MIN_LENGTH}-${PasswordPolicy.MAX_LENGTH} 位"
            }
            require(PasswordPolicy.isValidPassword(String(password))) {
                "密码只能包含字母和数字"
            }
            val salt = hasher.newSaltB64()
            prefs.passwordSalt = salt
            prefs.passwordHash = hasher.hashPasswordWithSaltB64(password, salt)
            prefs.failedAttempts = 0
            prefs.lockoutUntil = 0L
            prefs.lockoutLevel = 0
        } finally {
            password.wipe()
        }
    }
}

class VerifyPasswordUseCase @Inject constructor(
    private val hasher: PasswordHasher,
    private val prefs: CredentialStore,
    private val clock: AuthClock
) {
    companion object {
        const val MAX_ATTEMPTS = 5

        /** P0-3：指数退避阶梯 30s → 1min → 5min，封顶 5min。 */
        val LOCKOUT_TIERS_MS = longArrayOf(30_000L, 60_000L, 300_000L)
    }

    operator fun invoke(password: CharArray): PasswordResult = try {
        val now = clock.now()
        val until = prefs.lockoutUntil
        if (until > now) {
            PasswordResult.Locked(until - now)
        } else {
            // 锁定期已自然结束：清零失败计数，但保留 lockoutLevel 以维持退避升级。
            if (until != 0L) {
                prefs.failedAttempts = 0
                prefs.lockoutUntil = 0L
            }
            val salt = prefs.passwordSalt
            val hash = prefs.passwordHash
            if (salt == null || hash.isNullOrBlank()) {
                PasswordResult.NoPassword
            } else if (hasher.verifyPassword(password, salt, hash)) {
                prefs.failedAttempts = 0
                prefs.lockoutUntil = 0L
                prefs.lockoutLevel = 0 // 成功解锁重置退避等级
                PasswordResult.Success
            } else {
                val attempts = prefs.failedAttempts + 1
                prefs.failedAttempts = attempts
                if (attempts >= MAX_ATTEMPTS) {
                    val tier = prefs.lockoutLevel.coerceIn(0, LOCKOUT_TIERS_MS.lastIndex)
                    val duration = LOCKOUT_TIERS_MS[tier]
                    prefs.lockoutLevel = (tier + 1).coerceAtMost(LOCKOUT_TIERS_MS.lastIndex)
                    prefs.lockoutUntil = now + duration
                    prefs.failedAttempts = 0
                    PasswordResult.Locked(duration)
                } else {
                    PasswordResult.Failure(MAX_ATTEMPTS - attempts)
                }
            }
        }
    } finally {
        password.wipe()
    }
}

/** 修改启动密码必须先校验旧密码，避免进入设置页即可重置凭据。 */
class ChangePasswordUseCase @Inject constructor(
    private val verifyPassword: VerifyPasswordUseCase,
    private val setupPassword: SetupPasswordUseCase
) {
    operator fun invoke(current: CharArray, new: CharArray): Result<Unit> = runCatching {
        try {
            when (val result = verifyPassword(current)) {
                PasswordResult.Success -> Unit
                PasswordResult.NoPassword -> error("尚未设置密码")
                is PasswordResult.Failure -> error("当前密码错误，还可尝试 ${result.remaining} 次")
                is PasswordResult.Locked -> error("尝试次数过多，请稍后再试")
            }
            setupPassword(new).getOrThrow()
        } finally {
            current.wipe()
            new.wipe()
        }
    }
}

/** 返回绝对的解锁时间戳（未锁定或已过期返回 0），供 UI 直接计算倒计时。 */
class LockoutStateUseCase @Inject constructor(
    private val prefs: CredentialStore,
    private val clock: AuthClock
) {
    operator fun invoke(): Long {
        val until = prefs.lockoutUntil
        return if (until > clock.now()) until else 0L
    }
}

class EnableBiometricUseCase @Inject constructor(
    private val prefs: CredentialStore
) {
    operator fun invoke(encryptedToken: String) {
        prefs.biometricToken = encryptedToken
        prefs.biometricEnabled = true
    }
}

class DisableBiometricUseCase @Inject constructor(
    private val prefs: CredentialStore
) {
    operator fun invoke() = prefs.clearBiometric()
}

class VerifyBiometricUseCase @Inject constructor(
    private val prefs: CredentialStore
) {
    operator fun invoke(plainToken: String): Boolean {
        if (!prefs.biometricEnabled || prefs.biometricToken.isNullOrBlank()) return false
        // 能通过认证绑定的 Cipher 解开密文本身已证明认证成功；再比对令牌常量做二次防篡改。
        return plainToken == AuthConstants.UNLOCK_TOKEN
    }
}

class UnlockUseCase @Inject constructor(private val session: SessionManager) {
    operator fun invoke() = session.unlock()
}

class LockUseCase @Inject constructor(private val session: SessionManager) {
    operator fun invoke() = session.lock()
}
