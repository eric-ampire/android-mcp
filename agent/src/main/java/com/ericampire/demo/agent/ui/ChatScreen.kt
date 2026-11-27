package com.ericampire.demo.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ericampire.demo.agent.ChatItem
import com.ericampire.demo.agent.ChatUiState

/** Prompts for the talk, from a single call to a multi-step plan and an error recovery. */
private val demoPrompts =
    listOf(
        "Which vehicles do I have?",
        "Lock my jet ski",
        "Get my jet ski ready for Saturday",
        "Is anything overdue on my vehicles?",
        "Check my submarine",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onNewConversation: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.items.size) {
        if (state.items.isNotEmpty()) listState.animateScrollToItem(state.items.lastIndex)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Agent") },
                actions = {
                    TextButton(onClick = onRefreshApps) { Text("Refresh") }
                    TextButton(onClick = onNewConversation) { Text("New chat") }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            ConnectedApps(state)
            state.warning?.let { Banner(it) }
            if (state.isThinking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    when (item) {
                        is ChatItem.User -> Bubble(item.text, fromUser = true)
                        is ChatItem.Assistant -> Bubble(item.text, fromUser = false)
                        is ChatItem.ToolCall -> ToolCallCard(item)
                        is ChatItem.Error -> Banner(item.text)
                    }
                }
            }

            if (state.items.isEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(demoPrompts) { prompt ->
                        SuggestionChip(onClick = { input = prompt }, label = { Text(prompt) })
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Ask something…") },
                )
                Button(
                    onClick = {
                        onSend(input)
                        input = ""
                    },
                    enabled = input.isNotBlank() && !state.isThinking,
                ) { Text("Send") }
            }
        }
    }
}

@Composable
private fun ConnectedApps(state: ChatUiState) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.apps, key = { it.packageName }) { app ->
                AssistChip(
                    onClick = { expanded = !expanded },
                    label = { Text("${app.label} · ${app.functions.size} tools") },
                )
            }
        }
        if (expanded) {
            state.apps.forEach { app ->
                app.functions.forEach { function ->
                    Text(
                        text = "${app.label} → ${function.id.substringAfterLast('#')}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun Bubble(
    text: String,
    fromUser: Boolean,
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            text = text,
            modifier =
                Modifier
                    .widthIn(max = 300.dp)
                    .background(
                        color = if (fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .padding(12.dp),
        )
    }
}

@Composable
private fun ToolCallCard(item: ChatItem.ToolCall) {
    val (statusLabel, detail, isError) =
        when (val status = item.status) {
            ChatItem.ToolCall.Status.Running -> Triple("running…", null, false)
            is ChatItem.ToolCall.Status.Done -> Triple("done", status.result, false)
            is ChatItem.ToolCall.Status.Failed -> Triple("error", status.error, true)
        }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "AppFunction · ${item.appLabel} · $statusLabel",
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = "${item.functionName}(${item.arguments})",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodySmall,
            )
            detail?.let {
                Text(
                    text = it,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Banner(text: String) {
    Text(
        text = text,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp))
                .padding(12.dp),
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodySmall,
    )
}
