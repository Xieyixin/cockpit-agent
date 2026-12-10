package com.leo.cockpitagent.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leo.agent.core.demo.Prompts
import com.leo.agent.core.loop.AgentEvent
import com.leo.agent.core.loop.AgentSession
import com.leo.agent.core.loop.ApprovalGate
import com.leo.agent.core.loop.ApprovalRequest
import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolSpec
import com.leo.cockpitagent.agent.McpAgentRuntime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/** 聊天页的状态持有者,负责连接 MCP 并把 AgentEvent 转成 UiItem。 */
class ChatViewModel : ViewModel() {

    /** 生成列表项 ID,保证 LazyColumn key 唯一。 */
    private val nextId = AtomicLong(1L)

    /** 当前会话的完整历史。 */
    private val session = AgentSession(Prompts.COCKPIT)

    /** 正在运行的 Agent 任务,重置时取消。 */
    private var job: Job? = null

    /** 挂起中的审批结果,用户点击后完成它。 */
    private var pendingApproval: CompletableDeferred<Boolean>? = null

    /** MCP 运行时,连接成功后可用。 */
    private var runtime: McpAgentRuntime? = null

    /** 等待 MCP 连接完成,发送消息前先 await。 */
    private val ready = CompletableDeferred<McpAgentRuntime>()

    /** 内部可变状态。 */
    private val _state = MutableStateFlow(ChatUiState())

    /** 暴露给 Compose 的只读状态。 */
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    /** 审批闸门:把待审批请求放进状态,等弹窗返回结果。 */
    private val gate = ApprovalGate { request ->
        val deferred = CompletableDeferred<Boolean>()
        pendingApproval = deferred
        _state.update { it.copy(approval = request) }
        deferred.await()
    }

    init {
        // 启动时连接进程内 MCP 服务端,发现工具后标记为已连接。
        viewModelScope.launch {
            runCatching { McpAgentRuntime.connect(gate) }
                .onSuccess { connected ->
                    runtime = connected
                    _state.update {
                        it.copy(mcp = McpStatus.Connected(connected.toolCount))
                    }
                    ready.complete(connected)
                }
                .onFailure { error ->
                    val message = error.message ?: "未知错误"
                    _state.update {
                        it.copy(
                            mcp = McpStatus.Failed(message),
                            error = "MCP 连接失败：$message",
                        )
                    }
                    ready.completeExceptionally(error)
                }
        }
    }

    /** 更新输入框内容。 */
    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

    /** 发送当前输入,等待 MCP 就绪后启动一轮 Agent 循环。 */
    fun send() {
        val text = _state.value.input.trim()
        if (text.isEmpty() || _state.value.running) return

        _state.update {
            it.copy(
                items = it.items + UiItem.User(nextId.getAndIncrement(), text),
                input = "",
                running = true,
                error = null,
            )
        }

        job = viewModelScope.launch {
            val connected = try {
                ready.await()
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        running = false,
                        error = "MCP 尚未连接：${error.message ?: "未知错误"}",
                    )
                }
                return@launch
            }

            connected.loop.run(session, text).collect { event -> handle(event) }
        }
    }

    /** 用户确认或拒绝当前审批请求。 */
    fun resolveApproval(approved: Boolean) {
        pendingApproval?.complete(approved)
        pendingApproval = null
        _state.update { it.copy(approval = null) }
    }

    /** 取消当前任务并清空会话,保留 MCP 连接状态。 */
    fun reset() {
        job?.cancel()
        job = null
        pendingApproval?.complete(false)
        pendingApproval = null
        session.clear()

        val mcp = _state.value.mcp
        _state.value = ChatUiState(mcp = mcp)
    }

    /** ViewModel 销毁时关闭 MCP 连接并释放挂起审批。 */
    override fun onCleared() {
        pendingApproval?.complete(false)
        runtime?.close()
        runtime = null
        super.onCleared()
    }

    /** 把 AgentEvent 分发到对应的 UI 更新。 */
    private fun handle(event: AgentEvent) {
        when (event) {
            is AgentEvent.AssistantDelta -> appendDelta(event.text)
            is AgentEvent.AssistantCompleted -> finishAssistant()
            is AgentEvent.ToolStarted -> addTool(event.call, event.spec)

            is AgentEvent.ApprovalRequested -> updateTool(event.call.id) {
                it.copy(status = ToolStatus.AWAITING)
            }

            is AgentEvent.ApprovalResolved -> updateTool(event.call.id) {
                it.copy(status = if (event.approved) ToolStatus.RUNNING else ToolStatus.DENIED)
            }

            is AgentEvent.ToolFinished -> updateTool(event.call.id) { tool ->
                // 被拒绝的调用保留“已拒绝”状态,不覆盖成普通失败。
                if (tool.status == ToolStatus.DENIED) {
                    tool.copy(result = event.result.content)
                } else {
                    tool.copy(
                        status = if (event.result.isError) ToolStatus.FAILED else ToolStatus.DONE,
                        result = event.result.content,
                    )
                }
            }

            is AgentEvent.Completed -> _state.update {
                it.copy(running = false, approval = null)
            }

            is AgentEvent.Failed -> {
                finishAssistant()
                _state.update {
                    it.copy(running = false, approval = null, error = event.message)
                }
            }
        }
    }

    /** 追加流式文本;没有正在输出的助手消息就新建一条。 */
    private fun appendDelta(delta: String) {
        _state.update { current ->
            val items = current.items.toMutableList()
            val index = items.indexOfLast { it is UiItem.Assistant && it.streaming }

            if (index >= 0) {
                val assistant = items[index] as UiItem.Assistant
                items[index] = assistant.copy(text = assistant.text + delta)
            } else {
                items += UiItem.Assistant(
                    id = nextId.getAndIncrement(),
                    text = delta,
                    streaming = true,
                )
            }

            current.copy(items = items)
        }
    }

    /** 结束当前流式输出,去掉光标。 */
    private fun finishAssistant() {
        _state.update { current ->
            current.copy(
                items = current.items.map {
                    if (it is UiItem.Assistant && it.streaming) it.copy(streaming = false) else it
                },
            )
        }
    }

    /** 新增一张工具卡片,初始状态由是否需要审批决定。 */
    private fun addTool(call: ToolCall, spec: ToolSpec) {
        _state.update { current ->
            if (current.items.any { it is UiItem.Tool && it.callId == call.id }) {
                return@update current
            }

            current.copy(
                items = current.items + UiItem.Tool(
                    id = nextId.getAndIncrement(),
                    callId = call.id,
                    name = spec.name,
                    arguments = call.arguments.toString(),
                    risk = spec.risk,
                    requiresApproval = spec.requiresApproval,
                    status = if (spec.requiresApproval) ToolStatus.AWAITING else ToolStatus.RUNNING,
                ),
            )
        }
    }

    /** 按 callId 找到工具卡片并更新。 */
    private fun updateTool(callId: String, transform: (UiItem.Tool) -> UiItem.Tool) {
        _state.update { current ->
            current.copy(
                items = current.items.map { item ->
                    if (item is UiItem.Tool && item.callId == callId) transform(item) else item
                },
            )
        }
    }
}
