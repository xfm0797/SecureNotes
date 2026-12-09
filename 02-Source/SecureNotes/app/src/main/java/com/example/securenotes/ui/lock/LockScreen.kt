package com.example.securenotes.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay

@Composable
fun LockScreen() {
    val vm: LockViewModel = hiltViewModel()

    // 只在锁定期内启动计时协程，且以 lockoutUntil 为 key，避免常驻死循环每秒重组整页。
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vm.lockoutUntil) {
        now = System.currentTimeMillis()
        while (vm.lockoutUntil > System.currentTimeMillis()) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val remainingSeconds = ((vm.lockoutUntil - now) / 1000).coerceAtLeast(0L)

    val biometricLauncher = rememberBiometricLauncher(
        title = "解锁安全笔记",
        subtitle = "验证指纹或人脸以查看笔记",
        onAuthenticated = { cipher -> vm.onBiometricAuthenticated(cipher) },
        onError = vm::reportBiometricError
    )

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(padding)
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = if (vm.isSetupMode) "欢迎使用安全笔记" else "请输入启动密码",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (vm.isSetupMode) "首次使用，请设置 6-12 位字母或数字密码" else "笔记已加密保护",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(32.dp))
            OutlinedTextField(
                value = vm.pin,
                onValueChange = vm::onPinChange,
                label = { Text(if (vm.isSetupMode) "设置密码" else "密码") },
                singleLine = true,
                enabled = remainingSeconds == 0L,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (vm.isSetupMode) vm.submitNewPassword() else vm.submitPassword()
                },
                enabled = vm.pin.length >= 6 && remainingSeconds == 0L,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (vm.isSetupMode) "设置并进入" else "解锁")
            }

            if (remainingSeconds > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "已锁定，请等待 ${remainingSeconds} 秒",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (vm.biometricEnabled && !vm.isSetupMode && remainingSeconds == 0L) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    vm.prepareBiometricDecryptCipher()?.let(biometricLauncher)
                }) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("使用生物识别解锁")
                }
            }

            if (vm.message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = vm.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
