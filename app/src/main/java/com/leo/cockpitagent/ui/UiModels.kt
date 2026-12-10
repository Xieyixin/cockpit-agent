package com.leo.cockpitagent.ui

import com.leo.agent.core.loop.ApprovalRequest
import com.leo.agent.core.model.RiskLevel

/** 聊天列表中渲染的一项。 */
sealed interface UiItem {
    /** 列表项唯一 ID。 */
    val id: Long

    /** 用户消息气泡。 */
    data class User(
        override val id: Long,
        /** 消息文本。 */
        val text: String,
    ) : UiItem

    /** 助手消息气泡。 */
    data class Assistant(
        override val id: Long,
        /** 已收到的文本。 */
        val text: String,
        /** 是否还在流式输出。 */
        val streaming: Boolean,
    ) : UiItem

    /** 工具调用卡片。 */
    data class Tool(
        override val id: Long,
        /** 对应的工具调用 ID。 */
        val callId: String,
        /** 工具名。 */
        val name: String,
        /** 参数 JSON 文本。 */
        val arguments: String,
        /** 风险等级。 */
        val risk: RiskLevel,
        /** 是否需要审批。 */
        val requiresApproval: Boolean,
        /** 当前执行状态。 */
        val status: ToolStatus,
        /** 执行结果,未完成时为 null。 */
        val result: String? = null,
    ) : UiItem
}

/** 工具卡片的执行状态。 */
enum class ToolStatus {
    /** 等待用户审批。 */
    AWAITING,

    /** 正在执行。 */
    RUNNING,

    /** 执行成功。 */
    DONE,

    /** 用户拒绝执行。 */
    DENIED,

    /** 执行失败。 */
    FAILED,
}

/** MCP 工具层的连接状态。 */
sealed interface McpStatus {
    /** 正在连接和发现工具。 */
    data object Connecting : McpStatus

    /** 已连接,并带有发现到的工具数量。 */
    data class Connected(val toolCount: Int) : McpStatus

    /** 连接失败。 */
    data class Failed(val message: String) : McpStatus
}

/** 聊天页完整 UI 状态。 */
data class ChatUiState(
    /** 消息列表。 */
    val items: List<UiItem> = emptyList(),
    /** 输入框内容。 */
    val input: String = "",
    /** 是否有一轮 Agent 正在运行。 */
    val running: Boolean = false,
    /** 当前待审批请求,非空时弹窗。 */
    val approval: ApprovalRequest? = null,
    /** 需要展示的错误信息。 */
    val error: String? = null,
    /** MCP 工具层状态。 */
    val mcp: McpStatus = McpStatus.Connecting,
)

/** 工具状态的中文文案。 */
val ToolStatus.label: String
    get() = when (this) {
        ToolStatus.AWAITING -> "等待确认"
        ToolStatus.RUNNING -> "执行中"
        ToolStatus.DONE -> "完成"
        ToolStatus.DENIED -> "已拒绝"
        ToolStatus.FAILED -> "失败"
    }

/** 风险等级的中文文案。 */
fun RiskLevel.label(): String = when (this) {
    RiskLevel.READ -> "只读"
    RiskLevel.REVERSIBLE -> "可逆"
    RiskLevel.IRREVERSIBLE -> "需确认"
    RiskLevel.SAFETY_CRITICAL -> "安全关键"
}
