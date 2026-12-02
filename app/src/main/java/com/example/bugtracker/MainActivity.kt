package com.example.bugtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.bugtracker.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as BugTrackerApp).repository
        setContent {
            MaterialTheme {
                var showForm by rememberSaveable { mutableStateOf(false) }   // survives rotation
                if (showForm) {
                    val formVm: IssueFormViewModel = viewModel(factory = viewModelFactory {
                        initializer { IssueFormViewModel(repo, createSavedStateHandle()) }
                    })
                    IssueFormScreen(formVm, onDone = { showForm = false })
                } else {
                    val listVm: IssueListViewModel = viewModel(factory = viewModelFactory {
                        initializer { IssueListViewModel(repo) }
                    })
                    IssueListScreen(listVm, onNew = { showForm = true })
                }
            }
        }
    }
}
