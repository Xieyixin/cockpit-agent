package com.leo.agent.core.loop

import com.leo.agent.core.model.ChatMessage
import com.leo.agent.core.model.LlmClient
import com.leo.agent.core.model.LlmEvent
import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec
import com.leo.agent.core.tool.ToolRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 最小 Agent Loop：
 * 模型流式输出 -> 收集 tool calls -> 审批 -> 执行工具 -> 结果回填 -> 下一轮。
 */
class AgentLoop(
    private val llm: LlmClient,
    private val tools: ToolRegistry,
    private val approvalGate: ApprovalGate = AutoApproveGate,
    private val contextManager: ContextManager = ContextManager(),
    private val maxSteps: Int = 8,
) {

    fun run(session: AgentSession, userInput: String): Flow<AgentEvent> = flow {
        session.add(ChatMessage.User(userInput))
        var step = 0

        while (step < maxSteps) {
            step++

            val text = StringBuilder()
            val toolCalls = mutableListOf<ToolCall>()
            var failure: String? = null

            llm.stream(
                systemPrompt = session.systemPrompt,
                messages = contextManager.trim(session.messages),
                tools = tools.specs(),
            ).collect { event ->
                when (event) {
                    is LlmEvent.TextDelta -> {
                        text.append(event.text)
                        emit(AgentEvent.AssistantDelta(event.text))
                    }

                    is LlmEvent.ToolCallReady -> toolCalls += event.call
                    LlmEvent.Done -> Unit
                    is LlmEvent.Failed -> failure = event.message
                }
            }

            val streamFailure = failure
            if (streamFailure != null) {
                emit(AgentEvent.Failed(streamFailure))
                return@flow
            }

            session.add(ChatMessage.Assistant(text.toString(), toolCalls.toList()))
            if (text.isNotBlank()) {
                emit(AgentEvent.AssistantCompleted(text.toString()))
            }

            if (toolCalls.isEmpty()) {
                emit(AgentEvent.Completed(text.toString()))
                return@flow
            }

            for (call in toolCalls) {
                val tool = tools.get(call.name)
                if (tool == null) {
                    val unknownSpec = ToolSpec(
                        name = call.name,
                        description = "未知工具",
                        parameters = buildJsonObject { put("type", "object") },
                    )
                    emit(AgentEvent.ToolStarted(call, unknownSpec))
                    val result = ToolResult("未知工具：${call.name}", isError = true)
                    emit(AgentEvent.ToolFinished(call, result))
                    session.add(ChatMessage.Tool(call.id, result.content, result.isError))
                    continue
                }

                emit(AgentEvent.ToolStarted(call, tool.spec))

                if (tool.spec.requiresApproval) {
                    emit(AgentEvent.ApprovalRequested(call, tool.spec))
                    val approved = approvalGate.approve(ApprovalRequest(call, tool.spec))
                    emit(AgentEvent.ApprovalResolved(call, approved))

                    if (!approved) {
                        val denied = ToolResult("用户拒绝执行该操作", isError = true)
                        emit(AgentEvent.ToolFinished(call, denied))
                        session.add(ChatMessage.Tool(call.id, denied.content, denied.isError))
                        continue
                    }
                }

                val result = try {
                    tool.execute(call.arguments)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    ToolResult(
                        content = "工具执行失败：${error.message ?: "未知错误"}",
                        isError = true,
                    )
                }

                emit(AgentEvent.ToolFinished(call, result))
                session.add(ChatMessage.Tool(call.id, result.content, result.isError))
            }
        }

        emit(AgentEvent.Failed("超过最大步数（$maxSteps），已停止。"))
    }
}
