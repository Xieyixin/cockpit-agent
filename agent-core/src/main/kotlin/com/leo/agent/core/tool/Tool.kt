package com.leo.agent.core.tool

import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec
import kotlinx.serialization.json.JsonObject

interface Tool {
    val spec: ToolSpec

    suspend fun execute(arguments: JsonObject): ToolResult
}
