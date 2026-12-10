package com.leo.agent.core.loop

import com.leo.agent.core.model.ChatMessage

/** 一场会话的完整消息历史,跨轮次复用。 */
class AgentSession(
    /** 本会话使用的系统提示词。 */
    val systemPrompt: String,
    /** 可选的历史消息,用于恢复会话。 */
    initial: List<ChatMessage> = emptyList(),
) {
    /** 内部保存的完整历史。 */
    private val history = initial.toMutableList()

    /** 返回只读快照,避免外部直接修改。 */
    val messages: List<ChatMessage>
        get() = history.toList()

    /** 追加一条消息,仅限核心模块内部使用。 */
    internal fun add(message: ChatMessage) {
        history += message
    }

    /** 清空会话历史。 */
    fun clear() {
        history.clear()
    }
}
