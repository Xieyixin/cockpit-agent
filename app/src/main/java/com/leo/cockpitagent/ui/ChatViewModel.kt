package com.leo.cockpitagent.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leo.agent.core.demo.DemoAgent
import com.leo.agent.core.demo.Prompts
import com.leo.agent.core.loop.AgentEvent
import com.leo.agent.core.loop.AgentSession
import com.leo.agent.core.loop.ApprovalGate
import com.leo.agent.core.loop.ApprovalRequest
import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

class ChatViewModel : ViewModel() {

    private val nextId = AtomicLong(1L)
    private val session = AgentSession(Prompts.COCKPIT)
    private var job: Job? = null
    private var pendingApproval: CompletableDeferred<Boolean>? = null

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private val gate = object : ApprovalGate {
        override suspend fun approve(request: ApprovalRequest): Boolean {
            val deferred = CompletableDeferred<Boolean>()
            pendingApproval = deferred
            _state.update { it.copy(approval = request) }
            return deferred.await()
        }
    }

    private val runtime = DemoAgent.create(approvalGate = gate)

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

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
            runtime.loop.run(session, text).collect { event -> handle(event) }
        }
    }

    fun resolveApproval(approved: Boolean) {
        pendingApproval?.complete(approved)
        pendingApproval = null
        _state.update { it.copy(approval = null) }
    }

    fun reset() {
        job?.cancel()
        job = null
        pendingApproval?.complete(false)
        pendingApproval = null
        session.clear()
        _state.value = ChatUiState()
    }

    override fun onCleared() {
        pendingApproval?.complete(false)
        super.onCleared()
    }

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

    private fun finishAssistant() {
        _state.update { current ->
            current.copy(
                items = current.items.map {
                    if (it is UiItem.Assistant && it.streaming) it.copy(streaming = false) else it
                },
            )
        }
    }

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
