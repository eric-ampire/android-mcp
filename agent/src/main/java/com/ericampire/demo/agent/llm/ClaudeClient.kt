package com.ericampire.demo.agent.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A tool call the model asked for. */
data class ToolUse(
    val id: String,
    val name: String,
    val input: JsonObject,
)

/** One model turn: optional text, optional tool calls, and the raw content to keep in history. */
data class ClaudeTurn(
    val text: String?,
    val toolUses: List<ToolUse>,
    val stopReason: String?,
    val rawContent: JsonArray,
)

/**
 * Minimal client for the Claude Messages API with tool use.
 * The model only chooses which tool to call; execution stays on the phone.
 */
class ClaudeClient(
    private val apiKey: String,
    private val model: String,
    private val httpClient: OkHttpClient =
        OkHttpClient.Builder()
            .readTimeout(60, TimeUnit.SECONDS)
            .build(),
) {
    suspend fun createMessage(
        system: String,
        tools: List<JsonObject>,
        messages: List<JsonObject>,
    ): ClaudeTurn =
        withContext(Dispatchers.IO) {
            val body =
                buildJsonObject {
                    put("model", model)
                    put("max_tokens", MAX_TOKENS)
                    put("system", system)
                    put("tools", JsonArray(tools))
                    put("messages", JsonArray(messages))
                }
            val request =
                Request.Builder()
                    .url(ENDPOINT)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", API_VERSION)
                    .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Claude API error ${response.code}: $responseBody")
                }
                parseTurn(responseBody)
            }
        }

    companion object {
        private const val ENDPOINT = "https://api.anthropic.com/v1/messages"
        private const val API_VERSION = "2023-06-01"
        private const val MAX_TOKENS = 1024
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        /** Parses a Messages API response body. Pure function, unit tested. */
        fun parseTurn(responseBody: String): ClaudeTurn {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val content = root["content"]?.jsonArray ?: JsonArray(emptyList())
            val texts = mutableListOf<String>()
            val toolUses = mutableListOf<ToolUse>()
            for (block in content.map { it.jsonObject }) {
                when (block["type"]?.jsonPrimitive?.contentOrNull) {
                    "text" -> block["text"]?.jsonPrimitive?.contentOrNull?.let(texts::add)
                    "tool_use" ->
                        toolUses +=
                            ToolUse(
                                id = block.getValue("id").jsonPrimitive.content,
                                name = block.getValue("name").jsonPrimitive.content,
                                input = block["input"]?.jsonObject ?: JsonObject(emptyMap()),
                            )
                }
            }
            return ClaudeTurn(
                text = texts.joinToString("\n").ifBlank { null },
                toolUses = toolUses,
                stopReason = root["stop_reason"]?.jsonPrimitive?.contentOrNull,
                rawContent = content,
            )
        }
    }
}
