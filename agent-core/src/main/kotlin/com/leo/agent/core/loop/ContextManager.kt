package com.leo.agent.core.loop

import com.leo.agent.core.model.ChatMessage

/** 极简上下文裁剪,防止历史无限增长。 */
class ContextManager(
    /** 最多保留的消息条数。 */
    private val maxMessages: Int = 16,
) {

    /** 裁剪消息:只留最近若干条,并避免从孤立的工具结果开头。 */
    fun trim(messages: List<ChatMessage>): List<ChatMessage> {
        if (messages.size <= maxMessages) return messages

        var start = messages.size - maxMessages
        while (start < messages.size && messages[start] is ChatMessage.Tool) {
            start++
        }

        // 尽量从一条用户消息开始,保证对话结构完整。
        val userStart = (start until messages.size)
            .firstOrNull { messages[it] is ChatMessage.User }
        if (userStart != null) start = userStart

        return messages.subList(start, messages.size).toList()
    }
}
