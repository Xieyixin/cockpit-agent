package com.leo.agent.core.model

import kotlinx.serialization.json.JsonObject

/**
 * 与具体模型厂商无关的对话消息。
 *
 * 真实接入时，各 Provider 负责把这些消息翻译成自己的协议格式。
 */
sealed interface ChatMessage {
    data class System(val text: String) : ChatMessage

    data class User(val text: String) : ChatMessage

    data class Assistant(
        val text: String,
        val toolCalls: List<ToolCall> = emptyList(),
    ) : ChatMessage

    data class Tool(
        val toolCallId: String,
        val content: String,
        val isError: Boolean = false,
    ) : ChatMessage
}

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
)
