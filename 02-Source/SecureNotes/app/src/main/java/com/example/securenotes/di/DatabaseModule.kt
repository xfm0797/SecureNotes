package com.example.securenotes.di

import android.content.Context
import com.example.securenotes.data.crypto.CryptoManager
import com.example.securenotes.data.local.NoteDao
import com.example.securenotes.data.local.NotesDatabase
import com.example.securenotes.data.preferences.SecurityPreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        crypto: CryptoManager,
        prefs: SecurityPreferences
    ): NotesDatabase {
        // 数据库口令为随机 32 字节，由 Keystore 主密钥加密后存于 SharedPreferences。
        // 即使拿到 db 文件，没有 Keystore 中的密钥也无法打开。
        val passphrase = prefs.encryptedDatabasePassphrase
            ?.let { encrypted ->
                runCatching { crypto.decryptBytes(encrypted) }.getOrElse { cause ->
                    // 不静默新建空库：那会让用户以为数据丢了。给出可诊断的失败原因。
                    throw IllegalStateException(
                        "数据库密钥已失效，无法打开本地笔记。请从加密备份恢复（不要卸载 App）。",
                        cause
                    )
                }
            }
            ?: crypto.randomBytes(32).also { prefs.encryptedDatabasePassphrase = crypto.encryptBytes(it) }
        return NotesDatabase.build(context, passphrase)
    }

    @Provides
    @Singleton
    fun provideNoteDao(database: NotesDatabase): NoteDao = database.noteDao()
}
