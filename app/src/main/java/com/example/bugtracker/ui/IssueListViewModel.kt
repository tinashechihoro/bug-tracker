package com.example.bugtracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.Issue
import com.example.bugtracker.data.local.Status
import com.example.bugtracker.data.remote.FakeServerInterceptor
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class IssueListViewModel(private val repo: IssueRepository) : ViewModel() {
    val issues: StateFlow<List<Issue>> = repo.issues
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val online: StateFlow<Boolean> = FakeServerInterceptor.online

    fun setOnline(value: Boolean) {
        FakeServerInterceptor.online.value = value
        if (value) syncNow()
    }

    fun syncNow() = viewModelScope.launch { repo.sync() }

    fun advanceStatus(issue: Issue) = viewModelScope.launch {
        val next = Status.entries[(issue.status.ordinal + 1) % Status.entries.size]
        repo.update(issue.copy(status = next))
    }

    fun delete(issue: Issue) = viewModelScope.launch { repo.delete(issue) }
}
