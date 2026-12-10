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
 * 最小 Agent Loop:模型流式输出 -> 收集工具调用 -> 审批 -> 执行 -> 结果回填 -> 下一轮。
 *
 * @param llm 模型客户端
 * @param tools 可用工具注册表
 * @param approvalGate 审批闸门,高风险工具执行前调用
 * @param contextManager 发送给模型前的历史裁剪器
 * @param maxSteps 最多循环轮数,防止死循环
 */
class AgentLoop(
    private val llm: LlmClient,
    private val tools: ToolRegistry,
    private val approvalGate: ApprovalGate = AutoApproveGate,
    private val contextManager: ContextManager = ContextManager(),
    private val maxSteps: Int = 8,
) {

    /** 执行一轮用户请求,持续发事件直到完成或失败。 */
    fun run(session: AgentSession, userInput: String): Flow<AgentEvent> = flow {
        session.add(ChatMessage.User(userInput))
        var step = 0

        while (step < maxSteps) {
            step++

            // 收集本轮模型的文本和工具调用。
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

            // 先把模型这一轮回复写入历史,再执行工具。
            session.add(ChatMessage.Assistant(text.toString(), toolCalls.toList()))
            if (text.isNotBlank()) {
                emit(AgentEvent.AssistantCompleted(text.toString()))
            }

            // 没有工具调用说明任务结束。
            if (toolCalls.isEmpty()) {
                emit(AgentEvent.Completed(text.toString()))
                return@flow
            }

            // 依次执行本轮所有工具调用。
            for (call in toolCalls) {
                val tool = tools.get(call.name)
                if (tool == null) {
                    // 模型编造了不存在的工具,回填错误让它自行修正。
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

                // 高风险工具先暂停,等待用户审批。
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

                // 执行工具,异常统一转成错误结果回填给模型。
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
