package com.leo.agent.core.tool

import com.leo.agent.core.model.ToolSpec

/** 工具注册表,按名字查找工具。 */
class ToolRegistry {
    /** 已注册的工具,保持插入顺序。 */
    private val tools = LinkedHashMap<String, Tool>()

    /** 注册一个工具,同名会覆盖。 */
    fun register(tool: Tool): ToolRegistry = apply {
        tools[tool.spec.name] = tool
    }

    /** 批量注册工具。 */
    fun registerAll(vararg tools: Tool): ToolRegistry = apply {
        tools.forEach(::register)
    }

    /** 按名字取工具,不存在返回 null。 */
    fun get(name: String): Tool? = tools[name]

    /** 返回所有工具描述,用于发给模型。 */
    fun specs(): List<ToolSpec> = tools.values.map { it.spec }
}
