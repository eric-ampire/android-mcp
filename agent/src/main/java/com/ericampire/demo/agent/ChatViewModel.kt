package com.ericampire.demo.agent

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ericampire.demo.agent.appfunctions.AppFunctionGateway
import com.ericampire.demo.agent.appfunctions.ConnectedApp
import com.ericampire.demo.agent.llm.ClaudeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val items: List<ChatItem> = emptyList(),
    val apps: List<ConnectedApp> = emptyList(),
    val isThinking: Boolean = false,
    val warning: String? = null,
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val gateway = AppFunctionGateway(application)
    private val agent = AgentLoop(gateway, ClaudeClient(BuildConfig.ANTHROPIC_API_KEY, BuildConfig.CLAUDE_MODEL))
    private var nextId = 0

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    init {
        refreshApps()
    }

    fun onInstrumentationError(message: String?) {
        if (message != null) {
            _state.update { it.copy(warning = "Launched without privileges: $message. Use start_agent.sh.") }
        }
    }

    fun refreshApps() {
        viewModelScope.launch {
            val warning =
                when {
                    !gateway.isSupported -> "AppFunctions are not supported on this device (Android 16+ needed)."
                    BuildConfig.ANTHROPIC_API_KEY.isBlank() -> "Add ANTHROPIC_API_KEY to local.properties and rebuild."
                    else -> null
                }
            val apps =
                try {
                    gateway.discover()
                } catch (e: SecurityException) {
                    _state.update { it.copy(warning = "Missing EXECUTE_APP_FUNCTIONS. Launch the app with start_agent.sh.") }
                    return@launch
                }
            val emptyWarning = if (apps.isEmpty()) "No app exposes AppFunctions yet: install Garage, then refresh." else null
            _state.update { it.copy(apps = apps, warning = warning ?: emptyWarning) }
        }
    }

    fun send(text: String) {
        val message = text.trim()
        if (message.isEmpty() || _state.value.isThinking) return
        upsert(ChatItem.User(id = "user-${nextId++}", text = message))
        _state.update { it.copy(isThinking = true) }

        viewModelScope.launch {
            try {
                agent.send(message, _state.value.apps, ::upsert)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                agent.reset()
                upsert(ChatItem.Error(id = "error-${nextId++}", text = "${e.message}\nConversation reset."))
            } finally {
                _state.update { it.copy(isThinking = false) }
            }
        }
    }

    fun newConversation() {
        agent.reset()
        _state.update { it.copy(items = emptyList()) }
    }

    /** Adds [item], or replaces the item with the same id (a tool call moving from running to done). */
    private fun upsert(item: ChatItem) {
        _state.update { current ->
            val index = current.items.indexOfFirst { it.id == item.id }
            val items =
                if (index >= 0) {
                    current.items.toMutableList().apply { set(index, item) }
                } else {
                    current.items + item
                }
            current.copy(items = items)
        }
    }
}
