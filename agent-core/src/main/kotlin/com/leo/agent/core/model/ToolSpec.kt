package com.leo.agent.core.model

import kotlinx.serialization.json.JsonObject

/** 工具描述,会直接发给模型。 */
data class ToolSpec(
    /** 工具名,模型调用时使用。 */
    val name: String,
    /** 工具用途说明,帮助模型判断何时调用。 */
    val description: String,
    /** 参数的 JSON Schema。 */
    val parameters: JsonObject,
    /** 风险等级,默认只读。 */
    val risk: RiskLevel = RiskLevel.READ,
    /** 是否需要用户确认,默认由风险等级推导。 */
    val requiresApproval: Boolean = risk.needsConfirmation,
)

/** 工具执行结果。 */
data class ToolResult(
    /** 返回给模型的内容。 */
    val content: String,
    /** 是否表示执行失败。 */
    val isError: Boolean = false,
)
