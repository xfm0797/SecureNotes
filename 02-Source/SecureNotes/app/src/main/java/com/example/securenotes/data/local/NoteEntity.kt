package com.example.securenotes.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 标题与正文落库前均经过 AES-256-GCM 加密（isEncrypted=true 时）。
 * 整个数据库文件另由 SQLCipher 加密，形成双层保护。
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val titleCipher: String,
    val contentCipher: String,
    val tag: String? = null,
    val isEncrypted: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
