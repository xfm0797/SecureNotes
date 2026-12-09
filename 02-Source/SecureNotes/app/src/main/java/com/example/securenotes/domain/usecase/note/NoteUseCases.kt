package com.example.securenotes.domain.usecase.note

import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.repository.BackupDataSource
import com.example.securenotes.domain.repository.BackupTarget
import com.example.securenotes.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveNotesUseCase @Inject constructor(private val repo: NoteRepository) {
    operator fun invoke(): Flow<List<Note>> = repo.observeNotes()
}

class ObserveNotesByTagUseCase @Inject constructor(private val repo: NoteRepository) {
    operator fun invoke(tag: String): Flow<List<Note>> = repo.observeNotesByTag(tag)
}

class ObserveTagsUseCase @Inject constructor(private val repo: NoteRepository) {
    operator fun invoke(): Flow<List<String>> = repo.observeTags()
}

class ObserveIntegrityErrorsUseCase @Inject constructor(private val repo: NoteRepository) {
    operator fun invoke(): Flow<String> = repo.integrityErrors
}

class SearchNotesUseCase @Inject constructor(private val repo: NoteRepository) {
    operator fun invoke(query: String): Flow<List<Note>> = repo.search(query)
}

class GetNoteUseCase @Inject constructor(private val repo: NoteRepository) {
    suspend operator fun invoke(id: Long): Note? = repo.getNote(id)
}

class SaveNoteUseCase @Inject constructor(private val repo: NoteRepository) {
    suspend operator fun invoke(note: Note): Long = repo.saveNote(note)
}

class DeleteNoteUseCase @Inject constructor(private val repo: NoteRepository) {
    suspend operator fun invoke(id: Long) = repo.deleteNote(id)
}

/** 领域层只认 BackupTarget + 抽象数据源，不依赖 Context / Uri / 具体编解码实现。 */
class ExportBackupUseCase @Inject constructor(
    private val repo: NoteRepository,
    private val backupDataSource: BackupDataSource
) {
    suspend operator fun invoke(target: BackupTarget, passphrase: CharArray) {
        backupDataSource.export(target, repo.getAllNotes(), passphrase)
    }
}

class ImportBackupUseCase @Inject constructor(
    private val repo: NoteRepository,
    private val backupDataSource: BackupDataSource
) {
    suspend operator fun invoke(source: BackupTarget, passphrase: CharArray) {
        // decode 成功后才触碰数据库；Repository.replaceAll 内部有事务保护。
        val notes = backupDataSource.import(source, passphrase)
        repo.replaceAll(notes)
    }
}
