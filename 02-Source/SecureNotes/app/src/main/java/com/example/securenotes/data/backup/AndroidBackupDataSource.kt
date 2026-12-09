package com.example.securenotes.data.backup

import android.content.Context
import android.net.Uri
import com.example.securenotes.data.crypto.BackupManager
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.repository.BackupDataSource
import com.example.securenotes.domain.repository.BackupTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** 通过 SAF ContentResolver 读写加密备份字节流；IO 统一切到 Dispatchers.IO。 */
@Singleton
class AndroidBackupDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val codec: BackupManager
) : BackupDataSource {

    override suspend fun export(
        target: BackupTarget,
        notes: List<Note>,
        passphrase: CharArray
    ): Unit = withContext(Dispatchers.IO) {
        val bytes = codec.encode(notes, passphrase)
        val stream = context.contentResolver.openOutputStream(Uri.parse(target.reference))
            ?: error("无法写入备份文件")
        stream.use { it.write(bytes) }
    }

    override suspend fun import(
        source: BackupTarget,
        passphrase: CharArray
    ): List<Note> = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(Uri.parse(source.reference))
            ?: error("无法读取备份文件")
        val bytes = stream.use { it.readBytes() }
        codec.decode(bytes, passphrase)
    }
}
