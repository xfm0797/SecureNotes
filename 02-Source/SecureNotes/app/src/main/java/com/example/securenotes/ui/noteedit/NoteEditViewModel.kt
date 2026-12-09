package com.example.securenotes.ui.noteedit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.usecase.note.DeleteNoteUseCase
import com.example.securenotes.domain.usecase.note.GetNoteUseCase
import com.example.securenotes.domain.usecase.note.SaveNoteUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NoteEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getNote: GetNoteUseCase,
    private val saveNote: SaveNoteUseCase,
    private val deleteNote: DeleteNoteUseCase
) : ViewModel() {

    private val noteId: Long = savedStateHandle.get<Long>("noteId") ?: 0L
    val isNew: Boolean get() = noteId == 0L

    var title by mutableStateOf("")
        private set
    var content by mutableStateOf("")
        private set
    var tag by mutableStateOf<String?>(null)
        private set
    var isEncrypted by mutableStateOf(true)
        private set
    var message by mutableStateOf("")
        private set
    var isSaving by mutableStateOf(false)
        private set

    /** 原始快照，用于判断是否有未保存改动，以及保留创建时间。 */
    private var original: Note? = null
    private var saved = false

    init {
        if (!isNew) {
            viewModelScope.launch {
                getNote(noteId)?.let { note ->
                    original = note
                    title = note.title
                    content = note.content
                    tag = note.tag
                    isEncrypted = note.isEncrypted
                }
            }
        }
    }

    fun onTitleChange(value: String) { title = value; dirty() }
    fun onContentChange(value: String) { content = value; dirty() }
    fun onTagChange(value: String?) { tag = value?.takeIf { it.isNotBlank() }; dirty() }
    fun onEncryptedChange(value: Boolean) { isEncrypted = value; dirty() }

    private fun dirty() { saved = false }

    /** 有内容且与初始快照不同（或新建笔记已输入内容）时视为未保存。 */
    fun hasUnsavedChanges(): Boolean {
        if (saved) return false
        val base = original
        return if (base == null) {
            title.isNotBlank() || content.isNotBlank() || !tag.isNullOrBlank()
        } else {
            title != base.title || content != base.content ||
                tag != base.tag || isEncrypted != base.isEncrypted
        }
    }

    fun save(onDone: () -> Unit) {
        if (isSaving) return
        if (title.isBlank() && content.isBlank()) {
            message = "标题和正文不能同时为空"
            return
        }
        isSaving = true
        viewModelScope.launch {
            try {
                val createdAt = original?.createdAt ?: System.currentTimeMillis()
                saveNote(
                    Note(
                        id = noteId,
                        title = title.trim(),
                        content = content,
                        tag = tag,
                        isEncrypted = isEncrypted,
                        createdAt = createdAt,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                saved = true
                onDone()
            } catch (e: Exception) {
                message = "保存失败：${e.message}"
            } finally {
                isSaving = false
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        if (isNew) {
            onDone()
            return
        }
        viewModelScope.launch {
            deleteNote(noteId)
            saved = true
            onDone()
        }
    }
}
