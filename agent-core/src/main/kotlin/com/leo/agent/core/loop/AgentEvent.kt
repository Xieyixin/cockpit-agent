package com.leo.agent.core.loop

import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec

/** AgentLoop 向外暴露的事件,UI 只依赖这一层。 */
sealed interface AgentEvent {
    /** 模型输出了一小段文本。 */
    data class AssistantDelta(val text: String) : AgentEvent

    /** 模型本轮文本输出完成。 */
    data class AssistantCompleted(val text: String) : AgentEvent

    /** 开始处理一次工具调用。 */
    data class ToolStarted(val call: ToolCall, val spec: ToolSpec) : AgentEvent

    /** 工具需要用户确认。 */
    data class ApprovalRequested(val call: ToolCall, val spec: ToolSpec) : AgentEvent

    /** 用户给出了审批结果。 */
    data class ApprovalResolved(val call: ToolCall, val approved: Boolean) : AgentEvent

    /** 工具执行完成,成功或失败都走这里。 */
    data class ToolFinished(val call: ToolCall, val result: ToolResult) : AgentEvent

    /** 整轮任务完成。 */
    data class Completed(val text: String) : AgentEvent

    /** 整轮任务失败或被中断。 */
    data class Failed(val message: String) : AgentEvent
}
