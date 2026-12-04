package com.leo.agent.core.model

import kotlinx.serialization.json.JsonObject

/**
 * 工具描述。parameters 是 JSON Schema，直接发给模型。
 */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
    val risk: RiskLevel = RiskLevel.READ,
    val requiresApproval: Boolean = risk.needsConfirmation,
)

data class ToolResult(
    val content: String,
    val isError: Boolean = false,
)
