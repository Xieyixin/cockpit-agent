package com.leo.agent.core.mock

import com.leo.agent.core.model.ChatMessage
import com.leo.agent.core.model.LlmClient
import com.leo.agent.core.model.LlmEvent
import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 确定性脚本模型:按关键词和当前步骤吐出工具调用,最后流式输出总结。
 * 这样 demo 不依赖网络和真实 API Key,录屏不会翻车。
 *
 * @param stepDelayMs 每次工具调用前的停顿
 * @param tokenDelayMs 每个文本块的流式间隔
 */
class MockLlmClient(
    private val stepDelayMs: Long = 220,
    private val tokenDelayMs: Long = 24,
) : LlmClient {

    /** 根据用户关键词选择流程,再按当前步骤决定下一动作。 */
    override fun stream(
        systemPrompt: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
    ): Flow<LlmEvent> = flow {
        delay(stepDelayMs)

        // 当前用户消息之后已经产生了几轮模型回复,即流程走到第几步。
        val lastUserIndex = messages.indexOfLast { it is ChatMessage.User }
        val step = messages.drop(lastUserIndex + 1).count { it is ChatMessage.Assistant }
        val userText = messages.lastOrNull { it is ChatMessage.User }
            ?.let { (it as ChatMessage.User).text }
            .orEmpty()

        when {
            userText.contains("车窗") -> emitWindowFlow(step, messages)
            userText.contains("冷") || userText.contains("空调") || userText.contains("热") ->
                emitClimateFlow(step, messages)

            else -> emitTripFlow(step, messages)
        }

        emit(LlmEvent.Done)
    }

    /** 出行规划流程:车况 -> 天气 -> 建日程 -> 总结。 */
    private suspend fun FlowCollector<LlmEvent>.emitTripFlow(
        step: Int,
        messages: List<ChatMessage>,
    ) {
        when (step) {
            0 -> emitTool("car_status", "call_car_1", buildJsonObject {})
            1 -> emitTool(
                "get_weather",
                "call_weather_1",
                buildJsonObject { put("location", "成都") },
            )

            2 -> emitTool(
                "calendar_create",
                "call_calendar_1",
                buildJsonObject {
                    put("title", "送孩子上学 → 机场")
                    put("start", "明天 07:00")
                    put("duration_minutes", 120)
                },
            )

            else -> streamText(finalTripText(messages))
        }
    }

    /** 调空调流程:先读车况,再设置温度。 */
    private suspend fun FlowCollector<LlmEvent>.emitClimateFlow(
        step: Int,
        messages: List<ChatMessage>,
    ) {
        when (step) {
            0 -> emitTool("car_status", "call_car_c1", buildJsonObject {})
            1 -> emitTool(
                "climate_set",
                "call_climate_1",
                buildJsonObject { put("temperature", 22) },
            )

            else -> streamText("已把空调目标温度调到 22°C。之外如果还觉得冷，可以让我再调高一点。")
        }
    }

    /** 开窗流程:先读车况,再请求开窗,最后解释安全策略结果。 */
    private suspend fun FlowCollector<LlmEvent>.emitWindowFlow(
        step: Int,
        messages: List<ChatMessage>,
    ) {
        when (step) {
            0 -> emitTool("car_status", "call_car_w1", buildJsonObject {})
            1 -> emitTool(
                "window_control",
                "call_window_1",
                buildJsonObject {
                    put("action", "open")
                },
            )

            else -> streamText(finalWindowText(messages))
        }
    }

    /** 发出一次工具调用事件。 */
    private suspend fun FlowCollector<LlmEvent>.emitTool(
        name: String,
        callId: String,
        arguments: JsonObject,
    ) {
        delay(stepDelayMs / 2)
        emit(LlmEvent.ToolCallReady(ToolCall(callId, name, arguments)))
    }

    /** 把文本按小块流式发出,模拟真实模型打字效果。 */
    private suspend fun FlowCollector<LlmEvent>.streamText(text: String) {
        text.chunked(6).forEach { chunk ->
            emit(LlmEvent.TextDelta(chunk))
            delay(tokenDelayMs)
        }
    }

    /** 根据最后一个工具结果生成出行总结,拒绝和失败不谎报成功。 */
    private fun finalTripText(messages: List<ChatMessage>): String {
        val lastTool = messages.lastOrNull { it is ChatMessage.Tool } as? ChatMessage.Tool
        val content = lastTool?.content.orEmpty()

        return when {
            content.contains("用户拒绝") ->
                "好的，日程没有创建。明早 6:40 出发、今晚补能的建议仍然有效，需要时我再帮你写日历。"

            lastTool?.isError == true ->
                "规划已经做完了，但日程创建失败。明早 6:40 出发，今晚建议把电量补到 80% 以上；需要我重试创建日程吗？"

            else ->
                "已为你规划：明早 6:40 出发，先送孩子上学再去机场。当前电量 23%，建议今晚补能；明天有小雨，路上留出 15 分钟余量。日程已创建。"
        }
    }

    /** 根据最后一个工具结果生成开窗总结。 */
    private fun finalWindowText(messages: List<ChatMessage>): String {
        val lastTool = messages.lastOrNull { it is ChatMessage.Tool } as? ChatMessage.Tool
        val content = lastTool?.content.orEmpty()

        return when {
            content.contains("用户拒绝") -> "好的，已取消开窗。"
            lastTool?.isError == true ->
                "已尝试开窗，但车辆正在行驶（42 km/h），安全策略拒绝执行。靠边停车后可以再试。"

            else -> "已打开主驾车窗。"
        }
    }
}
