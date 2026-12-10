package com.leo.agent.core.model

import kotlinx.coroutines.flow.Flow

/** 模型客户端抽象,AgentLoop 只依赖这个接口。 */
interface LlmClient {
    /**
     * 发起一轮流式对话。
     *
     * @param systemPrompt 系统提示词
     * @param messages 历史消息
     * @param tools 当前可用工具
     * @return 文本增量、工具调用和结束事件
     */
    fun stream(
        systemPrompt: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
    ): Flow<LlmEvent>
}
