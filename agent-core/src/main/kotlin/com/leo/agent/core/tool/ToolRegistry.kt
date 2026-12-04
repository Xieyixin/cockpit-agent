package com.leo.agent.core.tool

import com.leo.agent.core.model.ToolSpec

class ToolRegistry {
    private val tools = LinkedHashMap<String, Tool>()

    fun register(tool: Tool): ToolRegistry = apply {
        tools[tool.spec.name] = tool
    }

    fun registerAll(vararg tools: Tool): ToolRegistry = apply {
        tools.forEach(::register)
    }

    fun get(name: String): Tool? = tools[name]

    fun specs(): List<ToolSpec> = tools.values.map { it.spec }
}
