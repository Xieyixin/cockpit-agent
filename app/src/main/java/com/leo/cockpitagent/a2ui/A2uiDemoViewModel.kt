package com.leo.cockpitagent.a2ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.leo.a2ui.A2UI_VERSION
import com.leo.a2ui.A2uiAction
import com.leo.a2ui.A2uiFunctionCall
import com.leo.a2ui.A2uiMessage
import com.leo.a2ui.A2uiParser
import com.leo.a2ui.A2uiSurface
import com.leo.a2ui.asBoolean
import com.leo.a2ui.asDouble
import com.leo.cockpitagent.manager.MockClimateState
import com.leo.cockpitagent.manager.MockVehicleManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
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
    /** 模拟车辆当前的空调与座椅加热状态。 */
    val mockClimate: MockClimateState = MockClimateState(),
)

/** A2UI 演示页状态持有者:读脚本、逐条应用消息、模拟 Agent 回传。 */
class A2uiDemoViewModel(application: Application) : AndroidViewModel(application) {

    /** 内部可变状态。 */
    private val _state = MutableStateFlow(A2uiDemoUiState())

    /** 暴露给 Compose 的只读状态。 */
    val state: StateFlow<A2uiDemoUiState> = _state.asStateFlow()

    /** 本地函数实现表,名称必须与 LocalFunctionCatalog 的声明一致。 */
    private val localHandlers: Map<String, (A2uiFunctionCall) -> Unit> = mapOf(
        "applyClimate" to ::applyClimateLocally,
        "dismiss" to ::dismissLocally,
    )

    /** 本地动作白名单:确定性车控直接执行,不经过 Agent,大模型离线也能用。 */
    val localFunctions: Map<String, (A2uiFunctionCall) -> Unit> = localHandlers

    /** 可注入 Agent 提示词的函数目录,与本地白名单同源。 */
    val functionCatalog: List<LocalFunctionSpec> = LocalFunctionCatalog.specs

    /** 当前表面,随消息累积更新。 */
    private var surface: A2uiSurface? = null

    /** 流式播放任务,重播时取消。 */
    private var streamJob: Job? = null

    /** 模拟 Agent 回复任务,重播时一并取消。 */
    private var replyJob: Job? = null

    init {
        // 声明与实现必须一一对应,避免模型知道某个函数但本地执行不了。
        require(LocalFunctionCatalog.specs.map { it.name }.toSet() == localHandlers.keys) {
            "LocalFunctionCatalog 与本地实现不一致"
        }
        // 订阅模拟车控状态,点「应用」后界面能看到车端状态变化。
        viewModelScope.launch {
            MockVehicleManager.climate.collect { mock ->
                _state.update { it.copy(mockClimate = mock) }
            }
        }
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
            // 车控状态跨重播保留,与真实车辆一致。
            mockClimate = MockVehicleManager.climate.value,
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

    /** 接收服务端动作(event),模拟 Agent 处理后回传一条 updateDataModel。 */
    fun onAction(action: A2uiAction) {
        _state.update { it.copy(actionLog = (it.actionLog + action.toJson().toString()).takeLast(20)) }

        // 开放式动作走 Agent;确定性车控应使用 functionCall 走本地,不会到这里。
        val status = when (action.name) {
            "applyClimate" -> applyClimate(action.context)
            "dismiss" -> "已取消，参数未提交。"
            else -> "收到动作：${action.name}。"
        }

        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            delay(600)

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

    /** 本地执行空调应用:直接写 MockVehicleManager,不经过 Agent。 */
    private fun applyClimateLocally(call: A2uiFunctionCall) {
        // 界面动作直接把参数交给车控,模型或网络不可用也不影响这次操作。
        publishLocalStatus(call, applyClimate(call.args))
    }

    /** 本地取消动作:只更新文案,不产生 Agent 消息。 */
    private fun dismissLocally(call: A2uiFunctionCall) {
        publishLocalStatus(call, "已取消，参数未提交。")
    }

    /** 记录本地动作并直接更新状态文案。 */
    private fun publishLocalStatus(call: A2uiFunctionCall, status: String) {
        _state.update {
            it.copy(actionLog = (it.actionLog + "本地动作：" + call.toJson().toString()).takeLast(20))
        }
        val current = surface ?: return
        surface = current.copy(
            dataModel = current.dataModel.withValue("/climate/status", JsonPrimitive(status)),
        )
        publish()
    }

    /** 执行空调与座椅加热:温度走空调,座椅加热走加热开关。 */
    private fun applyClimate(context: JsonObject): String {
        // 温度先取整并夹到车控支持的范围,避免界面动作直接传入非法值。
        val temperature = context["temperature"].asDouble(22.0).toInt().coerceIn(16, 30)
        val seatHeating = context["seatHeating"].asBoolean(false)

        // 两个写操作分别下发给模拟车辆,等价于真车上的空调与座椅加热信号。
        MockVehicleManager.setClimateTemperature(temperature)
        MockVehicleManager.setHeating(seatHeating)

        return "已下发模拟车控：目标 ${temperature}°C，座椅加热${if (seatHeating) "开启" else "关闭"}。"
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
