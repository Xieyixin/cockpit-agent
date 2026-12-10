package com.leo.agent.core.model

import kotlinx.serialization.json.JsonObject

/** 与具体模型厂商无关的对话消息。 */
sealed interface ChatMessage {
    /** 系统提示词。 */
    data class System(val text: String) : ChatMessage

    /** 用户输入。 */
    data class User(val text: String) : ChatMessage

    /** 模型回复,可能包含工具调用。 */
    data class Assistant(
        /** 文本内容。 */
        val text: String,
        /** 本轮要执行的工具调用列表。 */
        val toolCalls: List<ToolCall> = emptyList(),
    ) : ChatMessage

    /** 工具执行结果。 */
    data class Tool(
        /** 对应的工具调用 ID,用于配对。 */
        val toolCallId: String,
        /** 结果内容,通常是 JSON 字符串。 */
        val content: String,
        /** 是否表示执行失败或用户拒绝。 */
        val isError: Boolean = false,
    ) : ChatMessage
}

/** 一次工具调用请求。 */
data class ToolCall(
    /** 调用 ID,用于和工具结果配对。 */
    val id: String,
    /** 工具名。 */
    val name: String,
    /** 调用参数(JSON)。 */
    val arguments: JsonObject,
)
