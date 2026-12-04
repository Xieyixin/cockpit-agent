package com.leo.agent.core.loop

import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec

/** AgentLoop 向外暴露的事件，UI 只依赖这一层。 */
sealed interface AgentEvent {
    data class AssistantDelta(val text: String) : AgentEvent

    data class AssistantCompleted(val text: String) : AgentEvent

    data class ToolStarted(val call: ToolCall, val spec: ToolSpec) : AgentEvent

    data class ApprovalRequested(val call: ToolCall, val spec: ToolSpec) : AgentEvent

    data class ApprovalResolved(val call: ToolCall, val approved: Boolean) : AgentEvent

    data class ToolFinished(val call: ToolCall, val result: ToolResult) : AgentEvent

    data class Completed(val text: String) : AgentEvent

    data class Failed(val message: String) : AgentEvent
}
