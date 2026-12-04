package com.leo.agent.core.model

/** 模型流式输出事件。 */
sealed interface LlmEvent {
    data class TextDelta(val text: String) : LlmEvent

    data class ToolCallReady(val call: ToolCall) : LlmEvent

    data object Done : LlmEvent

    data class Failed(val message: String) : LlmEvent
}
