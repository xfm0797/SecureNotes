package com.example.securenotes.data.repository

import androidx.room.withTransaction
import com.example.securenotes.data.local.NoteDao
import com.example.securenotes.data.local.NoteEntity
import com.example.securenotes.data.local.NotesDatabase
import com.example.securenotes.data.util.AppLogger
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.repository.NoteCipher
import com.example.securenotes.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository 对上层提供"明文"模型，落库前统一加密、读取后统一解密。
 *
 * 评审修复：
 * 1) 单条解密失败被隔离并上报，不再让整条 Flow 崩溃；
 * 2) replaceAll 用 Room 事务包裹，避免恢复备份中途失败导致数据全丢；
 * 3) 编辑时保留原 createdAt，避免每次保存都把创建时间重置为当前时间；
 * 4) 密文绑定 AAD 上下文，不同用途的密文不可互换。
 */
@Singleton
class NoteRepositoryImpl @Inject constructor(
    private val dao: NoteDao,
    private val database: NotesDatabase,
    private val crypto: NoteCipher
) : NoteRepository {

    companion object {
        private const val TAG = "NoteRepository"
    }

    // replay=1：VM 的收集协程可能晚于首次解密失败，不能把告警丢掉。
    private val _integrityErrors = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 1)
    override val integrityErrors: Flow<String> = _integrityErrors.asSharedFlow()

    override fun observeNotes(): Flow<List<Note>> =
        dao.observeAll().map { it.toDomainList() }

    override fun observeNotesByTag(tag: String): Flow<List<Note>> =
        dao.observeByTag(tag).map { it.toDomainList() }

    override fun observeTags(): Flow<List<String>> = dao.observeTags()

    override fun search(query: String): Flow<List<Note>> = observeNotes().map { notes ->
        if (query.isBlank()) {
            notes
        } else {
            val keyword = query.trim()
            notes.filter { note ->
                note.title.contains(keyword, ignoreCase = true) ||
                    note.content.contains(keyword, ignoreCase = true)
            }
        }
    }

    override suspend fun getNote(id: Long): Note? {
        val entity = dao.findById(id) ?: return null
        return runCatching { entity.toDomain() }
            .onFailure { reportFailure(listOf(it)) }
            .getOrNull()
    }

    override suspend fun saveNote(note: Note): Long {
        // 无论调用方是否携带 createdAt，都以库中原值为准。
        val existing = if (note.id != 0L) dao.findById(note.id) else null
        return dao.upsert(
            note.toEntity(
                forcedId = note.id.takeIf { it != 0L },
                createdAt = existing?.createdAt ?: note.createdAt
            )
        )
    }

    override suspend fun deleteNote(id: Long) = dao.deleteById(id)

    override suspend fun getAllNotes(): List<Note> = dao.getAll().toDomainList()

    override suspend fun replaceAll(notes: List<Note>) {
        val entities = notes.map { it.toEntity(forcedId = null, createdAt = it.createdAt) }
        database.withTransaction {
            dao.clear()
            entities.forEach { dao.upsert(it) }
        }
    }

    // ── 映射与容错 ─────────────────────────────────────────────

    private fun List<NoteEntity>.toDomainList(): List<Note> {
        val failures = mutableListOf<Throwable>()
        val result = ArrayList<Note>(size)
        forEach { entity ->
            runCatching { entity.toDomain() }
                .onSuccess(result::add)
                .onFailure(failures::add)
        }
        reportFailure(failures)
        return result
    }

    private fun reportFailure(failures: List<Throwable>) {
        if (failures.isEmpty()) return
        failures.forEach { AppLogger.w(TAG, "笔记解密失败", it) }
        _integrityErrors.tryEmit(
            "有 ${failures.size} 条笔记无法解密，已跳过。可能是系统密钥已变更，请从加密备份恢复。"
        )
    }

    private fun NoteEntity.toDomain(): Note {
        val title = if (isEncrypted) crypto.decrypt(titleCipher) else titleCipher
        val content = if (isEncrypted) crypto.decrypt(contentCipher) else contentCipher
        return Note(
            id = id,
            title = title,
            content = content,
            tag = tag,
            isEncrypted = isEncrypted,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun Note.toEntity(forcedId: Long?, createdAt: Long): NoteEntity {
        val title = if (isEncrypted) crypto.encrypt(title) else title
        val content = if (isEncrypted) crypto.encrypt(content) else content
        return NoteEntity(
            id = forcedId ?: 0L,
            titleCipher = title,
            contentCipher = content,
            tag = tag,
            isEncrypted = isEncrypted,
            createdAt = createdAt,
            updatedAt = System.currentTimeMillis()
        )
    }
}
