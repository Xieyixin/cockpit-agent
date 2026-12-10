package com.leo.agent.core.tool

import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec
import kotlinx.serialization.json.JsonObject

/** 一个可被模型调用的工具。 */
interface Tool {
    /** 工具描述与风险等级。 */
    val spec: ToolSpec

    /** 执行工具并返回结果。 */
    suspend fun execute(arguments: JsonObject): ToolResult
}
