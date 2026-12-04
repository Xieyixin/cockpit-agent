package com.leo.agent.core.loop

import com.leo.agent.core.model.ToolCall
import com.leo.agent.core.model.ToolSpec

data class ApprovalRequest(
    val call: ToolCall,
    val spec: ToolSpec,
)

/**
 * 审批闸门。App 层实现成弹窗；CLI / 测试可注入自动同意或自动拒绝。
 */
fun interface ApprovalGate {
    suspend fun approve(request: ApprovalRequest): Boolean
}

object AutoApproveGate : ApprovalGate {
    override suspend fun approve(request: ApprovalRequest): Boolean = true
}
