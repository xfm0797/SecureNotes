package com.example.securenotes.domain.repository

import com.example.securenotes.domain.model.Note

/**
 * 备份目标的中立表示：仅保存一个字符串引用（Android 侧为 Uri.toString()，
 * 云同步侧可为对象键）。领域层因此不再依赖 Android SDK。
 */
data class BackupTarget(val reference: String)

/** 加密备份的读写边界，data 层提供平台实现，未来可替换为云端实现。 */
interface BackupDataSource {
    suspend fun export(target: BackupTarget, notes: List<Note>, passphrase: CharArray)
    suspend fun import(source: BackupTarget, passphrase: CharArray): List<Note>
}
