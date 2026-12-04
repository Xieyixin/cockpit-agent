package com.leo.agent.core.loop

import com.leo.agent.core.model.ChatMessage

/**
 * 一场会话的完整消息历史。跨轮次复用，ContextManager 只裁剪发给模型的那一份。
 */
class AgentSession(
    val systemPrompt: String,
    initial: List<ChatMessage> = emptyList(),
) {
    private val history = initial.toMutableList()

    val messages: List<ChatMessage>
        get() = history.toList()

    internal fun add(message: ChatMessage) {
        history += message
    }

    fun clear() {
        history.clear()
    }
}
