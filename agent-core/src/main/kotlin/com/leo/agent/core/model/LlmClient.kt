package com.leo.agent.core.model

import kotlinx.coroutines.flow.Flow

/**
 * 模型客户端抽象。
 *
 * MockLlmClient 是确定性脚本；后续接真实模型时，实现 Anthropic / OpenAI 兼容
 * 两种适配器即可，AgentLoop 不需要改。
 */
interface LlmClient {
    fun stream(
        systemPrompt: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
    ): Flow<LlmEvent>
}
