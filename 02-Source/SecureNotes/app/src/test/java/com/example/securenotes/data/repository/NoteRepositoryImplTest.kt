package com.example.securenotes.data.repository

import com.example.securenotes.data.local.NoteDao
import com.example.securenotes.data.local.NoteEntity
import com.example.securenotes.data.local.NotesDatabase
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.repository.NoteCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

/** 可逆的字段加解密替身：明文前缀标记，解密时对损坏串抛异常。 */
class FakeNoteCipher : NoteCipher {
    override fun encrypt(plainText: String): String = "ENC($plainText)"
    override fun decrypt(encoded: String): String {
        if (!encoded.startsWith("ENC(") || !encoded.endsWith(")")) {
            throw IllegalArgumentException("ciphertext tampered")
        }
        return encoded.removePrefix("ENC(").removeSuffix(")")
    }
}

/** 内存 DAO：保存最后写入的实体，并可注入损坏数据。 */
class FakeNoteDao : NoteDao {
    val store = MutableStateFlow<List<NoteEntity>>(emptyList())
    var lastUpserted: NoteEntity? = null

    override fun observeAll(): Flow<List<NoteEntity>> = store
    override fun observeByTag(tag: String): Flow<List<NoteEntity>> = store
    override fun observeTags(): Flow<List<String>> =
        MutableStateFlow(store.value.mapNotNull { it.tag }.distinct())
    override suspend fun findById(id: Long): NoteEntity? = store.value.firstOrNull { it.id == id }
    override suspend fun getAll(): List<NoteEntity> = store.value
    override suspend fun upsert(note: NoteEntity): Long {
        lastUpserted = note
        val exists = store.value.any { it.id == note.id && note.id != 0L }
        if (!exists) {
            val newId = if (note.id == 0L) (store.value.maxOfOrNull { it.id } ?: 0L) + 1 else note.id
            store.value = store.value + note.copy(id = newId)
            return newId
        }
        store.value = store.value.map { if (it.id == note.id) note else it }
        return note.id
    }
    override suspend fun deleteById(id: Long) { store.value = store.value.filterNot { it.id == id } }
    override suspend fun clear() { store.value = emptyList() }
}

class NoteRepositoryImplTest {

    private lateinit var dao: FakeNoteDao
    private lateinit var repo: NoteRepositoryImpl

    @Before
    fun setUp() {
        dao = FakeNoteDao()
        // database 在被测方法（saveNote/observeNotes/getAll）中不会被调用，mock 即可。
        repo = NoteRepositoryImpl(dao, mock(NotesDatabase::class.java), FakeNoteCipher())
    }

    @Test fun `保存新笔记时加密标题与正文`() = runTest {
        val id = repo.saveNote(Note(title = "标题", content = "正文"))
        assertTrue(id > 0)
        assertEquals("ENC(标题)", dao.lastUpserted?.titleCipher)
        assertEquals("ENC(正文)", dao.lastUpserted?.contentCipher)
    }

    @Test fun `编辑笔记时保留原 createdAt`() = runTest {
        val id = repo.saveNote(Note(title = "原", content = "文", createdAt = 1234L))
        val original = dao.findById(id)!!
        repo.saveNote(Note(id = id, title = "改", content = "文", createdAt = 9999L))

        val updated = dao.findById(id)!!
        assertEquals("编辑时不得以调用方的值覆盖创建时间", original.createdAt, updated.createdAt)
        assertEquals(1234L, updated.createdAt)
    }

    @Test fun `单条密文损坏不影响其他笔记`() = runTest {
        dao.store.value = listOf(
            NoteEntity(id = 1, titleCipher = "ENC(正常)", contentCipher = "ENC(内容)"),
            NoteEntity(id = 2, titleCipher = "BROKEN", contentCipher = "ENC(内容)"),
            NoteEntity(id = 3, titleCipher = "ENC(另一条)", contentCipher = "ENC(内容)")
        )
        val notes = repo.observeNotes().first()
        assertEquals(2, notes.size) // 损坏的第 2 条被跳过
        assertEquals("正常", notes[0].title)
        assertEquals("另一条", notes[1].title)
        val warning = repo.integrityErrors.first()
        assertTrue(warning.contains("1 条笔记无法解密"))
    }

    @Test fun `未加密笔记按明文读取`() = runTest {
        dao.store.value = listOf(
            NoteEntity(id = 1, titleCipher = "明文标题", contentCipher = "明文正文", isEncrypted = false)
        )
        val notes = repo.getAllNotes()
        assertEquals("明文标题", notes[0].title)
        assertEquals("明文正文", notes[0].content)
    }
}
