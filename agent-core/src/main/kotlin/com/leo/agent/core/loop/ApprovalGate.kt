package com.leo.agent.core.loop

import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolSpec

/** 一次待审批的工具调用。 */
data class ApprovalRequest(
    /** 原始工具调用。 */
    val call: ToolCall,
    /** 工具描述,含风险等级。 */
    val spec: ToolSpec,
)

/** 审批闸门,由 App 层实现成弹窗。 */
fun interface ApprovalGate {
    /** 返回 true 表示允许执行,false 表示拒绝。 */
    suspend fun approve(request: ApprovalRequest): Boolean
}

/** 自动同意,用于测试或无人值守场景。 */
object AutoApproveGate : ApprovalGate {
    /** 永远返回 true。 */
    override suspend fun approve(request: ApprovalRequest): Boolean = true
}
