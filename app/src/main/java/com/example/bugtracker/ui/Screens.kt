package com.example.bugtracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.bugtracker.data.local.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueListScreen(vm: IssueListViewModel, onNew: () -> Unit) {
    val issues by vm.issues.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val pending = issues.count { it.syncState != SyncState.SYNCED }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bug Tracker") },
                actions = {
                    Text(if (online) "Online" else "Offline", style = MaterialTheme.typography.labelLarge)
                    Switch(checked = online, onCheckedChange = vm::setOnline, modifier = Modifier.padding(horizontal = 8.dp))
                    IconButton(onClick = { vm.syncNow() }) { Icon(Icons.Default.Sync, "Sync now") }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onNew, icon = { Icon(Icons.Default.Add, null) }, text = { Text("New issue") })
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (pending > 0) {
                Surface(color = Color(0xFFFFF3CD), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "$pending change(s) waiting to sync" + if (!online) " — will retry when back online" else "",
                        modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (issues.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No issues yet. Tap “New issue”.") }
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(issues, key = { it.localId }) { IssueCard(it, vm) }
            }
        }
    }
}

@Composable
private fun IssueCard(issue: Issue, vm: IssueListViewModel) {
    val fmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PriorityChip(issue.priority)
                Spacer(Modifier.width(8.dp))
                Text(issue.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                SyncBadge(issue)
            }
            if (issue.description.isNotBlank()) {
                Text(issue.description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Created ${fmt.format(Date(issue.createdAt))}", style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
                AssistChip(onClick = { vm.advanceStatus(issue) }, label = { Text(issue.status.name.replace('_', ' ')) })
                IconButton(onClick = { vm.delete(issue) }) { Icon(Icons.Default.Delete, "Delete") }
            }
            issue.lastSyncError?.takeIf { issue.syncState != SyncState.SYNCED }?.let {
                Text("Last sync failed (attempt ${issue.syncAttempts}): $it", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun PriorityChip(p: Priority) {
    val c = when (p) {
        Priority.LOW -> Color(0xFF6C9A5B)
        Priority.MEDIUM -> Color(0xFF3F7CC4)
        Priority.HIGH -> Color(0xFFE08A1E)
        Priority.CRITICAL -> Color(0xFFC62828)
    }
    Surface(color = c, shape = MaterialTheme.shapes.small) {
        Text(p.name, color = Color.White, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun SyncBadge(issue: Issue) {
    val (icon, tint, label) = when (issue.syncState) {
        SyncState.SYNCED -> Triple(Icons.Default.CloudDone, Color(0xFF2E7D32), "Synced")
        else -> Triple(Icons.Default.CloudUpload, Color(0xFFE08A1E), "Pending")
    }
    Icon(icon, label, tint = tint)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueFormScreen(vm: IssueFormViewModel, onDone: () -> Unit) {
    val title by vm.title.collectAsStateWithLifecycle()
    val description by vm.description.collectAsStateWithLifecycle()
    val priority by vm.priority.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        if (state is SubmitState.SavedLocally) {
            vm.onSavedHandled()      // one-shot event: consume it or the next visit self-closes
            onDone()
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("New issue") },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.Default.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, vm::onTitle, label = { Text("Title *") }, singleLine = true,
                isError = state is SubmitState.Error, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, vm::onDescription, label = { Text("Description / steps to reproduce") },
                minLines = 4, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions.Default)
            Text("Priority", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Priority.entries.forEach { p ->
                    FilterChip(selected = priority == p.name, onClick = { vm.onPriority(p) }, label = { Text(p.name) })
                }
            }
            if (state is SubmitState.Error) Text((state as SubmitState.Error).message, color = MaterialTheme.colorScheme.error)
            Text("Drafts survive rotation and process death. Issues are saved on the device first and synced automatically.",
                style = MaterialTheme.typography.bodySmall)
            Button(onClick = vm::submit, enabled = state !is SubmitState.Saving, modifier = Modifier.fillMaxWidth()) {
                Text(if (state is SubmitState.Saving) "Saving…" else "Save issue")
            }
        }
    }
}
