package com.leo.cockpitagent.a2ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.leo.a2ui.A2UI_VERSION
import com.leo.a2ui.A2uiAction
import com.leo.a2ui.A2uiMessage
import com.leo.a2ui.A2uiParser
import com.leo.a2ui.A2uiSurface
import com.leo.a2ui.asBoolean
import com.leo.a2ui.asDouble
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A2UI 演示页的 UI 状态。 */
data class A2uiDemoUiState(
    /** 内置 JSONL 脚本的原始行。 */
    val messages: List<String> = emptyList(),
    /** 当前渲染表面,删除后为 null。 */
    val surface: A2uiSurface? = null,
    /** 用户动作回传记录。 */
    val actionLog: List<String> = emptyList(),
    /** 是否还在模拟流式接收。 */
    val streaming: Boolean = false,
    /** 解析或状态错误。 */
    val error: String? = null,
)

/** A2UI 演示页状态持有者:读脚本、逐条应用消息、模拟 Agent 回传。 */
class A2uiDemoViewModel(application: Application) : AndroidViewModel(application) {

    /** 内部可变状态。 */
    private val _state = MutableStateFlow(A2uiDemoUiState())

    /** 暴露给 Compose 的只读状态。 */
    val state: StateFlow<A2uiDemoUiState> = _state.asStateFlow()

    /** 当前表面,随消息累积更新。 */
    private var surface: A2uiSurface? = null

    /** 流式播放任务,重播时取消。 */
    private var streamJob: Job? = null

    /** 模拟 Agent 回复任务,重播时一并取消。 */
    private var replyJob: Job? = null

    init {
        // 进入页面立即开始播放内置脚本。
        replay()
    }

    /** 重新从第一行开始播放,用于演示协议流式渲染。 */
    fun replay() {
        streamJob?.cancel()
        replyJob?.cancel()
        surface = null

        val lines = loadScript()
        _state.value = A2uiDemoUiState(
            messages = lines,
            streaming = lines.isNotEmpty(),
            error = if (lines.isEmpty()) "找不到内置脚本 assets/a2ui/climate_demo.jsonl" else null,
        )
        if (lines.isEmpty()) return

        streamJob = viewModelScope.launch {
            for (line in lines) {
                delay(260)
                runCatching { A2uiParser.parseLine(line) }
                    .onSuccess { message -> apply(message) }
                    .onFailure { error ->
                        _state.update { it.copy(error = error.message ?: "消息解析失败") }
                    }
            }
            _state.update { it.copy(streaming = false) }
        }
    }

    /** 输入类组件写数据模型,立即触发对应文案重绘。 */
    fun onDataChange(path: String, value: kotlinx.serialization.json.JsonElement) {
        val current = surface ?: return
        surface = current.copy(dataModel = current.dataModel.withValue(path, value))
        publish()
    }

    /** 接收渲染端动作,写入日志并模拟 Agent 回传一条 updateDataModel。 */
    fun onAction(action: A2uiAction) {
        _state.update { it.copy(actionLog = (it.actionLog + action.toJson().toString()).takeLast(20)) }

        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            delay(600)
            val status = when (action.name) {
                "applyClimate" -> {
                    val temperature = action.context["temperature"].asDouble()
                    val seatHeating = action.context["seatHeating"].asBoolean()
                    "已应用：目标 ${temperature.toInt()}°C，座椅加热${if (seatHeating) "开启" else "关闭"}。"
                }

                "dismiss" -> "已取消，参数未提交。"
                else -> "收到动作：${action.name}。"
            }

            val reply = A2uiMessage.UpdateDataModel(
                surfaceId = action.surfaceId,
                path = "/climate/status",
                value = JsonPrimitive(status),
            )
            val current = surface ?: return@launch
            if (current.surfaceId != action.surfaceId) return@launch

            surface = current.apply(reply)
            val replyLine = buildJsonObject {
                put("version", A2UI_VERSION)
                put(
                    "updateDataModel",
                    buildJsonObject {
                        put("surfaceId", action.surfaceId)
                        put("path", "/climate/status")
                        put("value", status)
                    },
                )
            }.toString()
            _state.update {
                it.copy(surface = surface, messages = it.messages + replyLine)
            }
        }
    }

    /** 把一条协议消息应用到当前表面。 */
    private fun apply(message: A2uiMessage) {
        surface = when (message) {
            is A2uiMessage.DeleteSurface -> {
                if (surface?.surfaceId == message.surfaceId) null else surface
            }

            is A2uiMessage.CreateSurface -> A2uiSurface(
                surfaceId = message.surfaceId,
                catalogId = message.catalogId,
                theme = message.theme,
                sendDataModel = message.sendDataModel,
            )

            else -> {
                val current = surface
                if (current == null) {
                    val label = when (message) {
                        is A2uiMessage.UpdateComponents -> "updateComponents"
                        is A2uiMessage.UpdateDataModel -> "updateDataModel"
                        else -> "消息"
                    }
                    _state.update { it.copy(error = "收到 $label 前还没有 surface") }
                    return
                }
                current.apply(message)
            }
        }
        publish()
    }

    /** 把当前表面写回 UI 状态。 */
    private fun publish() {
        _state.update { it.copy(surface = surface) }
    }

    /** 从 assets 读取内置 JSONL,忽略空行。 */
    private fun loadScript(): List<String> {
        return runCatching {
            getApplication<Application>().assets
                .open("a2ui/climate_demo.jsonl")
                .bufferedReader(Charsets.UTF_8)
                .useLines { lines -> lines.filter { it.isNotBlank() }.toList() }
        }.getOrElse { emptyList() }
    }
}
