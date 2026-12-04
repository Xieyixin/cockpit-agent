package com.leo.agent.core.loop

import com.leo.agent.core.model.ChatMessage

/**
 * 极简上下文裁剪：只保留最近若干条，并避免从孤立的 tool 结果开头。
 * 后续可替换成摘要式压缩。
 */
class ContextManager(private val maxMessages: Int = 16) {

    fun trim(messages: List<ChatMessage>): List<ChatMessage> {
        if (messages.size <= maxMessages) return messages

        var start = messages.size - maxMessages
        while (start < messages.size && messages[start] is ChatMessage.Tool) {
            start++
        }
        val userStart = (start until messages.size)
            .firstOrNull { messages[it] is ChatMessage.User }
        if (userStart != null) start = userStart

        return messages.subList(start, messages.size).toList()
    }
}
