package com.example.securenotes.ui.lock

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

/**
 * 把 BiometricPrompt 包装成 Compose 可调用的 launcher。
 * 关键：CryptoObject 中的 Cipher 必须先由 Keystore 初始化，
 * 认证成功后系统才会允许使用它解密解锁令牌。
 *
 * 评审修复：
 * 1) Prompt 改为每次调用时创建，不再由 remember 长期持有 FragmentActivity；
 * 2) 回调通过 rememberUpdatedState 取最新闭包，配置变更后不会打到旧 ViewModel；
 * 3) 页面销毁时 cancelAuthentication()，避免弹窗与 Activity 生命周期错配；
 * 4) 启动前用 BiometricManager 检查可用性，给可读错误而不是抛 KeyPermanentlyInvalidatedException。
 */
@Composable
fun rememberBiometricLauncher(
    title: String = "验证身份",
    subtitle: String = "使用指纹或人脸继续",
    onAuthenticated: (Cipher) -> Unit,
    onError: (String) -> Unit
): (Cipher) -> Unit {
    val activity = LocalContext.current as FragmentActivity
    // 显式持有 State，回调里取 .value，确保配置变更后命中最新的 Activity / ViewModel 闭包。
    val currentActivity: State<FragmentActivity> = rememberUpdatedState(activity)
    val currentSuccess: State<(Cipher) -> Unit> = rememberUpdatedState(onAuthenticated)
    val currentError: State<(String) -> Unit> = rememberUpdatedState(onError)

    var activePrompt by remember { mutableStateOf<BiometricPrompt?>(null) }
    DisposableEffect(Unit) {
        onDispose { activePrompt?.cancelAuthentication() }
    }

    val launcher: (Cipher) -> Unit = { cipher ->
        val act = currentActivity.value
        val status = BiometricManager.from(act)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            currentError.value("设备未登记可用的强生物识别凭据")
        } else {
            val prompt = BiometricPrompt(
                act,
                ContextCompat.getMainExecutor(act),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        activePrompt = null
                        result.cryptoObject?.cipher?.let { currentSuccess.value(it) }
                            ?: currentError.value("认证结果缺少密钥")
                    }

                    override fun onAuthenticationFailed() = Unit // 允许重试

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        activePrompt = null
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        ) {
                            currentError.value(errString.toString())
                        }
                    }
                }
            )
            activePrompt = prompt
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText("取消")
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        }
    }

    return remember(title, subtitle) { launcher }
}
