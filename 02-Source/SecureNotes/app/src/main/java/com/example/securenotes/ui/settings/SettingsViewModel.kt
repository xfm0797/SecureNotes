package com.example.securenotes.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securenotes.data.crypto.CryptoManager
import com.example.securenotes.data.preferences.SecurityPreferences
import com.example.securenotes.domain.model.AuthConstants
import com.example.securenotes.domain.repository.BackupTarget
import com.example.securenotes.domain.usecase.auth.ChangePasswordUseCase
import com.example.securenotes.domain.usecase.auth.DisableBiometricUseCase
import com.example.securenotes.domain.usecase.auth.EnableBiometricUseCase
import com.example.securenotes.domain.usecase.auth.LockUseCase
import com.example.securenotes.domain.usecase.auth.PasswordPolicy
import com.example.securenotes.domain.usecase.note.ExportBackupUseCase
import com.example.securenotes.domain.usecase.note.ImportBackupUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.crypto.Cipher
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val crypto: CryptoManager,
    private val prefs: SecurityPreferences,
    private val enableBiometric: EnableBiometricUseCase,
    private val disableBiometric: DisableBiometricUseCase,
    private val changePasswordUseCase: ChangePasswordUseCase,
    private val exportBackup: ExportBackupUseCase,
    private val importBackup: ImportBackupUseCase,
    private val lock: LockUseCase
) : ViewModel() {

    var autoLockSeconds by mutableStateOf(prefs.autoLockSeconds)
        private set
    var biometricEnabled by mutableStateOf(prefs.biometricEnabled)
        private set
    var backupPassphrase by mutableStateOf("")
        private set
    var currentPassword by mutableStateOf("")
        private set
    var newPassword by mutableStateOf("")
        private set
    var message by mutableStateOf("")
        private set
    var isBusy by mutableStateOf(false)
        private set

    fun reportError(error: String) { message = error }

    fun onAutoLockChange(seconds: Long) {
        prefs.autoLockSeconds = seconds
        autoLockSeconds = seconds
    }

    fun onBackupPassphraseChange(value: String) { backupPassphrase = value }

    fun onCurrentPasswordChange(value: String) {
        if (value.length <= PasswordPolicy.MAX_LENGTH && value.all { it.isLetterOrDigit() }) {
            currentPassword = value
        }
    }

    fun onNewPasswordChange(value: String) {
        if (value.length <= PasswordPolicy.MAX_LENGTH && value.all { it.isLetterOrDigit() }) {
            newPassword = value
        }
    }

    /** 修复：修改密码必须校验旧密码，成功后强制重新解锁。 */
    fun changePassword() {
        changePasswordUseCase(currentPassword.toCharArray(), newPassword.toCharArray()).fold(
            onSuccess = {
                currentPassword = ""
                newPassword = ""
                message = "密码已更新，请重新解锁"
                lock()
            },
            onFailure = { message = it.message ?: "更新失败" }
        )
    }

    fun prepareBiometricEncryptCipher(): Cipher? =
        runCatching { crypto.biometricCipherForEncrypt() }
            .onFailure { message = "生物识别凭据不可用：${it.message}" }
            .getOrNull()

    /** 认证成功后把解锁令牌用生物识别密钥加密保存。 */
    fun finishBiometricSetup(cipher: Cipher) {
        val token = crypto.encodeWithCipher(cipher, AuthConstants.UNLOCK_TOKEN)
        enableBiometric(token)
        biometricEnabled = true
        message = "生物识别解锁已启用"
    }

    fun disableBiometricUnlock() {
        disableBiometric()
        biometricEnabled = false
        message = "生物识别解锁已关闭"
    }

    fun export(target: BackupTarget) {
        if (backupPassphrase.length < PasswordPolicy.BACKUP_MIN_LENGTH) {
            message = "备份口令至少 ${PasswordPolicy.BACKUP_MIN_LENGTH} 位"
            return
        }
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            runCatching { exportBackup(target, backupPassphrase.toCharArray()) }
                .onSuccess { message = "加密备份已导出，请妥善保管口令" }
                .onFailure { message = "导出失败：${it.message}" }
            isBusy = false
        }
    }

    fun import(source: BackupTarget) {
        if (backupPassphrase.length < PasswordPolicy.BACKUP_MIN_LENGTH) {
            message = "备份口令至少 ${PasswordPolicy.BACKUP_MIN_LENGTH} 位"
            return
        }
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            runCatching { importBackup(source, backupPassphrase.toCharArray()) }
                .onSuccess { message = "备份已恢复" }
                .onFailure { message = "恢复失败：${it.message}" }
            isBusy = false
        }
    }
}
