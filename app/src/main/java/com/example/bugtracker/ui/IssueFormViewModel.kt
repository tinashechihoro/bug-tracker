package com.example.bugtracker.ui

import androidx.lifecycle.*
import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.Priority
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface SubmitState {
    data object Editing : SubmitState
    data object Saving : SubmitState
    data object SavedLocally : SubmitState            // queued; will sync when online
    data class Error(val message: String) : SubmitState
}

class IssueFormViewModel(
    private val repo: IssueRepository,
    private val saved: SavedStateHandle
) : ViewModel() {
    // Draft survives rotation (ViewModel) AND system-initiated process death (SavedStateHandle)
    val title = saved.getStateFlow("title", "")
    val description = saved.getStateFlow("description", "")
    val priority = saved.getStateFlow("priority", Priority.MEDIUM.name)

    private val _state = MutableStateFlow<SubmitState>(SubmitState.Editing)
    val state: StateFlow<SubmitState> = _state.asStateFlow()

    fun onTitle(v: String) { saved["title"] = v }
    fun onDescription(v: String) { saved["description"] = v }
    fun onPriority(p: Priority) { saved["priority"] = p.name }

    fun submit() {
        if (title.value.isBlank()) { _state.value = SubmitState.Error("Title is required"); return }
        _state.value = SubmitState.Saving
        viewModelScope.launch {                         // not cancelled by rotation
            runCatching {
                repo.create(title.value.trim(), description.value.trim(), Priority.valueOf(priority.value))
            }.onSuccess {
                listOf("title", "description", "priority").forEach { saved.remove<String>(it) }
                _state.value = SubmitState.SavedLocally
            }.onFailure {
                _state.value = SubmitState.Error(it.message ?: "Could not save issue")
            }
        }
    }
}
