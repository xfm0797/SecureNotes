package com.example.securenotes.domain.repository

import com.example.securenotes.domain.model.Note
import kotlinx.coroutines.flow.Flow

interface NoteRepository {
    /** 单条密文解密失败等数据完整性告警，UI 可据此提示用户而非整页崩溃。 */
    val integrityErrors: Flow<String>

    fun observeNotes(): Flow<List<Note>>
    fun observeNotesByTag(tag: String): Flow<List<Note>>
    fun observeTags(): Flow<List<String>>
    fun search(query: String): Flow<List<Note>>

    suspend fun getNote(id: Long): Note?
    suspend fun saveNote(note: Note): Long
    suspend fun deleteNote(id: Long)
    suspend fun getAllNotes(): List<Note>
    suspend fun replaceAll(notes: List<Note>)
}
