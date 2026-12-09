package com.example.securenotes.domain.model

/** 领域层笔记模型，与存储 / UI 解耦。 */
data class Note(
    val id: Long = 0L,
    val title: String = "",
    val content: String = "",
    val tag: String? = null,
    val isEncrypted: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
