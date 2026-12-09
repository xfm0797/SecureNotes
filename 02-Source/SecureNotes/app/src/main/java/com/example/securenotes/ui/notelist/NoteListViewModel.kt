package com.example.securenotes.ui.notelist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securenotes.domain.model.Note
import com.example.securenotes.domain.usecase.auth.LockUseCase
import com.example.securenotes.domain.usecase.note.DeleteNoteUseCase
import com.example.securenotes.domain.usecase.note.ObserveIntegrityErrorsUseCase
import com.example.securenotes.domain.usecase.note.ObserveNotesByTagUseCase
import com.example.securenotes.domain.usecase.note.ObserveNotesUseCase
import com.example.securenotes.domain.usecase.note.ObserveTagsUseCase
import com.example.securenotes.domain.usecase.note.SearchNotesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class NoteListViewModel @Inject constructor(
    observeNotes: ObserveNotesUseCase,
    observeByTag: ObserveNotesByTagUseCase,
    observeTags: ObserveTagsUseCase,
    searchNotes: SearchNotesUseCase,
    observeIntegrityErrors: ObserveIntegrityErrorsUseCase,
    private val deleteNote: DeleteNoteUseCase,
    private val lock: LockUseCase
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val tagFlow = MutableStateFlow<String?>(null)

    var query by mutableStateOf("")
        private set
    var selectedTag by mutableStateOf<String?>(null)
        private set
    var warning by mutableStateOf("")
        private set
    var pendingDeleteNoteId by mutableStateOf<Long?>(null)
        private set

    val notes = combine(queryFlow.debounce(200), tagFlow) { q, tag -> q to tag }
        .flatMapLatest { (q, tag) ->
            when {
                q.isBlank() && tag == null -> observeNotes()
                q.isBlank() -> observeByTag(tag!!)
                tag == null -> searchNotes(q)
                else -> searchNotes(q).map { list -> list.filter { it.tag == tag } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<Note>())

    val tags = observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<String>())

    init {
        viewModelScope.launch {
            observeIntegrityErrors().collect { warning = it }
        }
    }

    fun onQueryChange(value: String) {
        query = value
        queryFlow.value = value
    }

    fun onTagSelected(tag: String?) {
        selectedTag = tag
        tagFlow.value = tag
    }

    fun requestDelete(id: Long) { pendingDeleteNoteId = id }
    fun cancelDelete() { pendingDeleteNoteId = null }

    fun confirmDelete() {
        val id = pendingDeleteNoteId ?: return
        pendingDeleteNoteId = null
        viewModelScope.launch { deleteNote(id) }
    }

    fun dismissWarning() { warning = "" }

    fun lockNow() = lock()
}
