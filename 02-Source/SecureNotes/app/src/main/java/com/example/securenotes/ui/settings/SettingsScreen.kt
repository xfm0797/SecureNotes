@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.securenotes.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.securenotes.domain.repository.BackupTarget
import com.example.securenotes.ui.lock.rememberBiometricLauncher

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm: SettingsViewModel = hiltViewModel()

    // Uri 在 UI 边界转换为中立的 BackupTarget，领域层不再接触 Android 类型。
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> uri?.let { vm.export(BackupTarget(it.toString())) } }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.import(BackupTarget(it.toString())) } }

    val biometricLauncher = rememberBiometricLauncher(
        title = "启用生物识别",
        subtitle = "验证指纹或人脸以绑定解锁凭据",
        onAuthenticated = { cipher -> vm.finishBiometricSetup(cipher) },
        onError = vm::reportError
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp)
        ) {
            SectionCard(title = "锁屏与安全") {
                Text("自动锁定", style = MaterialTheme.typography.titleSmall)
                listOf(30L to "30 秒", 60L to "1 分钟", 300L to "5 分钟", 0L to "从不").forEach { (seconds, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = vm.autoLockSeconds == seconds) {
                                vm.onAutoLockChange(seconds)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = vm.autoLockSeconds == seconds,
                            onClick = { vm.onAutoLockChange(seconds) }
                        )
                        Text(label)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("修改启动密码", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = vm.currentPassword,
                    onValueChange = vm::onCurrentPasswordChange,
                    label = { Text("当前密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vm.newPassword,
                    onValueChange = vm::onNewPasswordChange,
                    label = { Text("新密码（6-12 位字母或数字）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = vm::changePassword) { Text("保存密码") }

                Spacer(Modifier.height(8.dp))
                Text("生物识别解锁", style = MaterialTheme.typography.titleSmall)
                if (vm.biometricEnabled) {
                    TextButton(onClick = vm::disableBiometricUnlock) { Text("关闭生物识别") }
                } else {
                    TextButton(onClick = {
                        vm.prepareBiometricEncryptCipher()?.let(biometricLauncher)
                    }) {
                        Text("启用生物识别")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "加密备份") {
                Text(
                    "导出为加密文件，恢复时需输入相同口令。云同步接口可在此基础上接入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = vm.backupPassphrase,
                    onValueChange = vm::onBackupPassphraseChange,
                    label = { Text("备份口令（至少 6 位）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    Button(
                        enabled = !vm.isBusy,
                        onClick = { exportLauncher.launch("secure-notes-backup.snb") }
                    ) { Text("导出") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !vm.isBusy,
                        onClick = { importLauncher.launch(arrayOf("*/*")) }
                    ) { Text("恢复") }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "关于") {
                Text("安全笔记 v1.0.0", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Room + SQLCipher 整库加密；单条笔记 AES-256-GCM；密钥由 Android Keystore 托管。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (vm.message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(vm.message, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
