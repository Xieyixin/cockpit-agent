package com.leo.cockpitagent.ui

import com.leo.agent.core.loop.ApprovalRequest
import com.leo.agent.core.model.RiskLevel

sealed interface UiItem {
    val id: Long

    data class User(
        override val id: Long,
        val text: String,
    ) : UiItem

    data class Assistant(
        override val id: Long,
        val text: String,
        val streaming: Boolean,
    ) : UiItem

    data class Tool(
        override val id: Long,
        val callId: String,
        val name: String,
        val arguments: String,
        val risk: RiskLevel,
        val requiresApproval: Boolean,
        val status: ToolStatus,
        val result: String? = null,
    ) : UiItem
}

enum class ToolStatus {
    AWAITING,
    RUNNING,
    DONE,
    DENIED,
    FAILED,
}

data class ChatUiState(
    val items: List<UiItem> = emptyList(),
    val input: String = "",
    val running: Boolean = false,
    val approval: ApprovalRequest? = null,
    val error: String? = null,
)

val ToolStatus.label: String
    get() = when (this) {
        ToolStatus.AWAITING -> "等待确认"
        ToolStatus.RUNNING -> "执行中"
        ToolStatus.DONE -> "完成"
        ToolStatus.DENIED -> "已拒绝"
        ToolStatus.FAILED -> "失败"
    }

fun RiskLevel.label(): String = when (this) {
    RiskLevel.READ -> "只读"
    RiskLevel.REVERSIBLE -> "可逆"
    RiskLevel.IRREVERSIBLE -> "需确认"
    RiskLevel.SAFETY_CRITICAL -> "安全关键"
}
