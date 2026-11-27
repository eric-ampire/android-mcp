package com.ericampire.demo.agent

import com.ericampire.demo.agent.appfunctions.AppFunctionGateway
import com.ericampire.demo.agent.appfunctions.ClaudeToolConverter
import com.ericampire.demo.agent.appfunctions.ConnectedApp
import com.ericampire.demo.agent.appfunctions.FunctionCallResult
import com.ericampire.demo.agent.llm.ClaudeClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Everything the chat screen shows, including each AppFunction call made by the agent. */
sealed interface ChatItem {
    val id: String

    data class User(override val id: String, val text: String) : ChatItem

    data class Assistant(override val id: String, val text: String) : ChatItem

    data class ToolCall(
        override val id: String,
        val appLabel: String,
        val functionName: String,
        val arguments: String,
        val status: Status,
    ) : ChatItem {
        sealed interface Status {
            data object Running : Status

            data class Done(val result: String) : Status

            data class Failed(val error: String) : Status
        }
    }

    data class Error(override val id: String, val text: String) : ChatItem
}

/**
 * The agent loop: send the conversation and the discovered tools to the model, execute every
 * tool call it asks for through the platform, send the results back, repeat until it answers.
 */
class AgentLoop(
    private val gateway: AppFunctionGateway,
    private val claude: ClaudeClient,
) {
    private val history = mutableListOf<JsonObject>()

    fun reset() = history.clear()

    /**
     * Handles one user message. [emit] adds or replaces an item (same id) in the chat.
     */
    suspend fun send(
        userText: String,
        apps: List<ConnectedApp>,
        emit: (ChatItem) -> Unit,
    ) {
        val functionsByToolName =
            apps.flatMap { app -> app.functions.map { ClaudeToolConverter.toolName(it) to (app to it) } }.toMap()
        val tools = apps.flatMap { app -> app.functions.map(ClaudeToolConverter::convert) }

        history += message("user", JsonPrimitive(userText))

        repeat(MAX_STEPS) { step ->
            val turn = claude.createMessage(systemPrompt(apps), tools, history)
            history += message("assistant", turn.rawContent)
            turn.text?.let { emit(ChatItem.Assistant(id = "assistant-${history.size}-$step", text = it)) }

            if (turn.toolUses.isEmpty()) return

            val results =
                turn.toolUses.map { toolUse ->
                    val target = functionsByToolName[toolUse.name]
                    val item =
                        ChatItem.ToolCall(
                            id = toolUse.id,
                            appLabel = target?.first?.label ?: "Unknown app",
                            functionName = target?.second?.id?.substringAfterLast('#') ?: toolUse.name,
                            arguments = toolUse.input.toString(),
                            status = ChatItem.ToolCall.Status.Running,
                        )
                    emit(item)

                    val result =
                        if (target == null) {
                            FunctionCallResult.Failure("Unknown tool ${toolUse.name}.")
                        } else {
                            gateway.execute(target.second, toolUse.input)
                        }
                    when (result) {
                        is FunctionCallResult.Success -> emit(item.copy(status = ChatItem.ToolCall.Status.Done(result.json)))
                        is FunctionCallResult.Failure -> emit(item.copy(status = ChatItem.ToolCall.Status.Failed(result.message)))
                    }
                    toolResult(toolUse.id, result)
                }
            history += message("user", JsonArray(results))
        }
        emit(ChatItem.Error(id = "limit-${history.size}", text = "Stopped after $MAX_STEPS steps."))
    }

    private fun systemPrompt(apps: List<ConnectedApp>): String =
        buildString {
            appendLine("You are an assistant on the user's Android phone.")
            appendLine("You act through the tools that installed apps expose as AppFunctions. They run on the device.")
            appendLine("Never invent identifiers: get them from the tools. If a request is ambiguous, ask a short question.")
            appendLine("When a tool fails, read the error: it tells you how to recover.")
            appendLine("Answer briefly, in the user's language, and say what you did.")
            appendLine()
            appendLine("Connected apps:")
            apps.forEach { app ->
                appendLine("## ${app.label} (${app.packageName})")
                appendLine(app.instructions ?: "No instructions provided.")
            }
        }

    private fun message(
        role: String,
        content: kotlinx.serialization.json.JsonElement,
    ) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun toolResult(
        toolUseId: String,
        result: FunctionCallResult,
    ) = buildJsonObject {
        put("type", "tool_result")
        put("tool_use_id", toolUseId)
        when (result) {
            is FunctionCallResult.Success -> put("content", result.json)
            is FunctionCallResult.Failure -> {
                put("content", result.message)
                put("is_error", true)
            }
        }
    }

    private companion object {
        const val MAX_STEPS = 8
    }
}
