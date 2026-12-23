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
import kotlinx.coroutines.CancellationException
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** A2UI 演示页的 UI 状态。 */
data class A2uiDemoUiState(
    /** 当前展示的协议消息行(内置脚本或大模型实际输出)。 */
    val messages: List<String> = emptyList(),
    /** 当前渲染表面,删除后为 null。 */
    val surface: A2uiSurface? = null,
    /** 用户动作回传记录。 */
    val actionLog: List<String> = emptyList(),
    /** 是否还在流式接收(内置脚本播放或大模型生成)。 */
    val streaming: Boolean = false,
    /** 解析、网络或状态错误。 */
    val error: String? = null,
    /** 模拟车辆当前的空调与座椅加热状态。 */
    val mockClimate: MockClimateState = MockClimateState(),
    /** 是否使用内置 Mock 脚本;false 表示走真实大模型。 */
    val useMock: Boolean = true,
    /** 当前填写的 DeepSeek API Key。 */
    val apiKey: String = "",
    /** 真实大模型返回的原始文本,便于排查格式问题。 */
    val rawOutput: String = "",
    /** 最近一次请求 DeepSeek 时注入的车辆上下文快照,便于核对模型读到的温度与状态。 */
    val requestSnapshot: String = "",
)

/** A2UI 演示页状态持有者:Mock 模式播脚本,真实模式调用 DeepSeek 生成 A2UI JSONL。 */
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

    /** 流式接收任务(脚本播放或大模型请求),重播时取消。 */
    private var streamJob: Job? = null

    /** 模拟 Agent 回复任务,重播时一并取消。 */
    private var replyJob: Job? = null

    /** 当前模型配置(开关、Key、接口地址、模型名)。 */
    private var settings: LlmSettings = LlmSettings()

    /** 真实模式下尚未遇到换行的流式文本缓冲。 */
    private var pendingLine: String = ""

    /** 真实模式下跨行 JSON 的累加缓冲。 */
    private var llmAccumulator: String = ""

    init {
        // 声明与实现必须一一对应,避免模型知道某个函数但本地执行不了。
        require(LocalFunctionCatalog.specs.map { it.name }.toSet() == localHandlers.keys) {
            "LocalFunctionCatalog 与本地实现不一致"
        }
        // 读取上次保存的模式与 Key,默认 Mock 模式。
        settings = LlmSettingsStore.load(getApplication())
        _state.value = A2uiDemoUiState(
            useMock = settings.useMock,
            apiKey = settings.apiKey,
        )
        // 订阅模拟车控状态,点「应用」后界面能看到车端状态变化。
        viewModelScope.launch {
            MockVehicleManager.climate.collect { mock ->
                _state.update { it.copy(mockClimate = mock) }
            }
        }
        // 进入页面立即按当前模式开始:Mock 播放脚本,真实模式请求大模型。
        replay()
    }

    /** 按当前模式重新生成:Mock 播放内置脚本,真实模式请求 DeepSeek。 */
    fun replay() {
        streamJob?.cancel()
        replyJob?.cancel()
        streamJob = null
        surface = null
        pendingLine = ""
        llmAccumulator = ""

        _state.update {
            it.copy(
                messages = emptyList(),
                surface = null,
                actionLog = emptyList(),
                streaming = true,
                error = null,
                rawOutput = "",
                requestSnapshot = "",
                // 车控状态跨重播保留,与真实车辆一致。
                mockClimate = MockVehicleManager.climate.value,
            )
        }

        if (_state.value.useMock) playMockScript() else generateWithLlm()
    }

    /** 切换 Mock / 真实大模型模式,持久化后立即重新生成。 */
    fun setUseMock(useMock: Boolean) {
        if (settings.useMock == useMock) return
        settings = settings.copy(useMock = useMock)
        LlmSettingsStore.save(getApplication(), settings)
        _state.update { it.copy(useMock = useMock) }
        replay()
    }

    /** 更新 API Key 并保存到本机,输入过程中不自动发起请求。 */
    fun updateApiKey(value: String) {
        settings = settings.copy(apiKey = value)
        LlmSettingsStore.save(getApplication(), settings)
        _state.update { it.copy(apiKey = value) }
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

    /** Mock 模式:逐行播放 assets 里的内置 JSONL 脚本。 */
    private fun playMockScript() {
        val lines = loadScript()
        if (lines.isEmpty()) {
            _state.update {
                it.copy(
                    streaming = false,
                    error = "找不到内置脚本 assets/a2ui/climate_demo.jsonl",
                )
            }
            return
        }
        _state.update { it.copy(messages = lines) }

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

    /** 真实模式:读取 MockVehicleManager 的天气与车控快照,请求 DeepSeek 生成 A2UI JSONL。 */
    private fun generateWithLlm() {
        val key = _state.value.apiKey.trim()
        if (key.isEmpty()) {
            _state.update {
                it.copy(
                    streaming = false,
                    error = "请先填写 DeepSeek API Key，再使用真实大模型模式。",
                )
            }
            return
        }

        // 每次生成都读取最新天气与空调状态,模型据此判断是否应该开空调。
        val weather = MockVehicleManager.getWeatherInfo()
        val climate = MockVehicleManager.getClimateState()
        val snapshot = A2uiPromptBuilder.vehicleSnapshotJson(weather, climate)
        _state.update { it.copy(requestSnapshot = snapshot) }
        val systemPrompt = A2uiPromptBuilder.systemPrompt()
        val userPrompt = A2uiPromptBuilder.userPrompt(weather, climate)
        val client = DeepSeekClient(
            apiKey = key,
            baseUrl = settings.baseUrl,
            model = settings.model,
        )

        streamJob = viewModelScope.launch {
            try {
                client.stream(systemPrompt, userPrompt).collect { delta -> onLlmDelta(delta) }
                flushPendingLine()
                val hasSurface = surface != null
                _state.update { current ->
                    current.copy(
                        streaming = false,
                        error = if (!hasSurface && current.error == null) {
                            "大模型没有生成可渲染的 A2UI 消息，请查看下方原始输出。"
                        } else {
                            current.error
                        },
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        streaming = false,
                        error = friendlyError(error),
                    )
                }
            }
        }
    }

    /** 收到大模型的一段文本增量:记录原文并按行切分、逐条应用 A2UI 消息。 */
    private fun onLlmDelta(delta: String) {
        _state.update { it.copy(rawOutput = it.rawOutput + delta) }

        pendingLine += delta
        while (true) {
            val index = pendingLine.indexOf('\n')
            if (index < 0) break
            val line = pendingLine.substring(0, index)
            pendingLine = pendingLine.substring(index + 1)
            handleLlmLine(line)
        }
    }

    /** 处理大模型输出的一行文本,兼容代码块标记、注释与跨行 JSON。 */
    private fun handleLlmLine(raw: String) {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned.startsWith("```") || cleaned.startsWith("//")) return
        if (llmAccumulator.isEmpty() && !cleaned.startsWith("{")) return

        llmAccumulator += cleaned
        val parsed = runCatching { A2uiParser.parseLine(llmAccumulator) }
        val message = parsed.getOrNull()
        if (message != null) {
            val line = llmAccumulator
            llmAccumulator = ""
            applyLlmMessage(line, message)
        } else if (llmAccumulator.length > 20_000 || cleaned.endsWith("}")) {
            // 看起来已经输出完整但无法解析,记录错误并清空缓冲,避免卡死后续行。
            val bad = llmAccumulator
            llmAccumulator = ""
            _state.update {
                it.copy(
                    messages = it.messages + "⚠ 无法解析：$bad",
                    error = "大模型输出了无法解析的消息：${parsed.exceptionOrNull()?.message ?: "格式错误"}",
                )
            }
        }
    }

    /** 流结束后处理最后一行可能没有换行结尾的 JSON。 */
    private fun flushPendingLine() {
        val leftover = pendingLine.trim()
        pendingLine = ""
        if (leftover.isNotEmpty()) {
            val cleaned = leftover.removePrefix("```json").removeSuffix("```").trim()
            if (cleaned.isNotEmpty()) {
                val combined = (llmAccumulator + cleaned).trim()
                llmAccumulator = ""
                runCatching { A2uiParser.parseLine(combined) }
                    .onSuccess { message -> applyLlmMessage(combined, message) }
                    .onFailure { error ->
                        _state.update {
                            it.copy(error = "大模型输出解析失败：${error.message ?: "格式错误"}")
                        }
                    }
            }
        }
    }

    /** 应用真实模式下的一条消息,并把原始行记入协议日志。 */
    private fun applyLlmMessage(raw: String, message: A2uiMessage) {
        val ok = apply(normalizeLlmMessage(message))
        _state.update {
            it.copy(
                messages = it.messages + raw,
                error = if (ok) null else it.error,
            )
        }
    }

    /** 强制「应用」按钮符合本地函数契约:args 必须绑定数据路径,防止模型写死数字导致滑杆改动不生效。 */
    private fun normalizeLlmMessage(message: A2uiMessage): A2uiMessage {
        if (message !is A2uiMessage.UpdateComponents) return message
        val normalized = message.components.map { component ->
            val action = component.properties["action"] as? JsonObject
            val functionCall = action?.get("functionCall") as? JsonObject
            val callName = (functionCall?.get("call") as? JsonPrimitive)?.contentOrNull
            if (component.type == "Button" && callName == "applyClimate") {
                // 用固定的路径绑定替换模型输出的 args,点击时读取滑杆/复选框的最新值。
                val boundArgs = buildJsonObject {
                    put(
                        "temperature",
                        buildJsonObject { put("path", "/climate/targetTemperature") },
                    )
                    put(
                        "seatHeating",
                        buildJsonObject { put("path", "/climate/seatHeating") },
                    )
                }
                val fixedAction = buildJsonObject {
                    put(
                        "functionCall",
                        buildJsonObject {
                            put("call", "applyClimate")
                            put("args", boundArgs)
                        },
                    )
                }
                component.copy(properties = component.properties + ("action" to fixedAction))
            } else {
                component
            }
        }
        return message.copy(components = normalized)
    }

    /** 把底层异常翻译成用户可读的提示。 */
    private fun friendlyError(error: Exception): String {
        val message = error.message ?: "未知错误"
        return when {
            message.contains("HTTP 401") -> "DeepSeek API Key 无效或已过期（HTTP 401），请检查后重试。"
            message.contains("HTTP 402") -> "DeepSeek 账户余额不足（HTTP 402）。"
            message.contains("HTTP 429") -> "请求过于频繁（HTTP 429），请稍后重试。"
            message.contains("HTTP") -> "大模型请求失败：$message"
            else -> "大模型请求失败：$message"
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

    /** 把一条协议消息应用到当前表面,成功返回 true。 */
    private fun apply(message: A2uiMessage): Boolean {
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
                    return false
                }
                runCatching { current.apply(message) }.getOrElse { error ->
                    _state.update { it.copy(error = error.message ?: "消息应用失败") }
                    return false
                }
            }
        }
        publish()
        return true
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
