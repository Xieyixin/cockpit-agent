package com.leo.agent.core.model

/** 模型流式输出事件。 */
sealed interface LlmEvent {
    /** 一小段文本增量。 */
    data class TextDelta(val text: String) : LlmEvent

    /** 模型决定调用某个工具。 */
    data class ToolCallReady(val call: ToolCall) : LlmEvent

    /** 本轮模型输出结束。 */
    data object Done : LlmEvent

    /** 模型调用失败。 */
    data class Failed(val message: String) : LlmEvent
}
