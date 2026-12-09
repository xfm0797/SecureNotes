package com.example.securenotes.ui.lock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.example.securenotes.data.crypto.CryptoManager
import com.example.securenotes.data.preferences.SecurityPreferences
import com.example.securenotes.domain.usecase.auth.HasPasswordUseCase
import com.example.securenotes.domain.usecase.auth.LockoutStateUseCase
import com.example.securenotes.domain.usecase.auth.PasswordPolicy
import com.example.securenotes.domain.usecase.auth.PasswordResult
import com.example.securenotes.domain.usecase.auth.SetupPasswordUseCase
import com.example.securenotes.domain.usecase.auth.UnlockUseCase
import com.example.securenotes.domain.usecase.auth.VerifyBiometricUseCase
import com.example.securenotes.domain.usecase.auth.VerifyPasswordUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.crypto.Cipher
import javax.inject.Inject

@HiltViewModel
class LockViewModel @Inject constructor(
    private val crypto: CryptoManager,
    private val prefs: SecurityPreferences,
    hasPassword: HasPasswordUseCase,
    private val setupPassword: SetupPasswordUseCase,
    private val verifyPassword: VerifyPasswordUseCase,
    private val lockoutState: LockoutStateUseCase,
    private val verifyBiometricToken: VerifyBiometricUseCase,
    private val unlock: UnlockUseCase
) : ViewModel() {

    var isSetupMode by mutableStateOf(!hasPassword())
        private set
    var pin by mutableStateOf("")
        private set
    var message by mutableStateOf("")
        private set
    var biometricEnabled by mutableStateOf(prefs.biometricEnabled)
        private set

    /** 绝对时间戳；0 表示未锁定。 */
    var lockoutUntil by mutableLongStateOf(0L)
        private set

    init {
        refreshLockout()
    }

    /** 修复：直接取绝对时间戳，不再把"剩余毫秒"误当成时间戳。 */
    fun refreshLockout() {
        lockoutUntil = lockoutState()
    }

    fun reportBiometricError(error: String) {
        message = error
    }

    fun onPinChange(value: String) {
        if (value.length <= PasswordPolicy.MAX_LENGTH && value.all { it.isLetterOrDigit() }) {
            pin = value
            message = ""
        }
    }

    fun submitPassword() {
        if (!PasswordPolicy.isValidPassword(pin)) {
            message = "请输入 ${PasswordPolicy.MIN_LENGTH}-${PasswordPolicy.MAX_LENGTH} 位字母或数字密码"
            return
        }
        when (val result = verifyPassword(pin.toCharArray())) {
            PasswordResult.Success -> unlock()
            PasswordResult.NoPassword -> isSetupMode = true
            is PasswordResult.Failure -> {
                message = "密码错误，还可尝试 ${result.remaining} 次"
                pin = ""
            }
            is PasswordResult.Locked -> {
                refreshLockout()
                message = "尝试次数过多，请稍后再试"
                pin = ""
            }
        }
    }

    fun submitNewPassword() {
        setupPassword(pin.toCharArray()).fold(
            onSuccess = {
                isSetupMode = false
                pin = ""
                message = "密码设置成功，请牢记"
                unlock()
            },
            onFailure = { message = it.message ?: "设置失败" }
        )
    }

    /** 生物识别解锁第一步：准备解密 Cipher，随后交给 BiometricPrompt。 */
    fun prepareBiometricDecryptCipher(): Cipher? {
        val token = prefs.biometricToken ?: return null
        return runCatching { crypto.biometricCipherForDecrypt(token) }
            .onFailure {
                message = "生物识别凭据已失效，请用密码解锁后重新启用"
            }
            .getOrNull()
    }

    /** 生物识别解锁第二步：用认证后的 Cipher 解开令牌。 */
    fun onBiometricAuthenticated(cipher: Cipher) {
        val token = prefs.biometricToken ?: return
        runCatching { crypto.decodeWithCipher(cipher, token) }
            .onSuccess { plain ->
                if (verifyBiometricToken(plain)) {
                    unlock()
                } else {
                    message = "生物识别令牌无效，请重新启用"
                }
            }
            .onFailure { message = "解密失败：${it.message}" }
    }
}
