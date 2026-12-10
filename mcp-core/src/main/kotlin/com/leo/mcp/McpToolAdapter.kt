package com.leo.mcp

import com.leo.agent.core.model.RiskLevel
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec
import com.leo.agent.core.tool.Tool
import kotlinx.serialization.json.JsonObject

/**
 * 客户端风险策略。MCP 的 annotations 只是服务端提示,真正的审批策略必须由客户端决定。
 * 未知工具默认按不可逆处理,要求用户确认。
 *
 * @param overrides 按工具名强制指定的风险等级,优先级最高
 */
class McpRiskPolicy(
    private val overrides: Map<String, RiskLevel> = emptyMap(),
) {

    /** 计算某个 MCP 工具的风险等级。 */
    fun riskFor(tool: McpToolDefinition): RiskLevel {
        overrides[tool.name]?.let { return it }

        val annotations = tool.annotations
        return when {
            annotations?.readOnlyHint == true -> RiskLevel.READ
            annotations?.destructiveHint == true -> RiskLevel.IRREVERSIBLE
            else -> RiskLevel.IRREVERSIBLE
        }
    }
}

/**
 * 把远程 MCP 工具包装成本地 Tool,让 AgentLoop 无需感知协议。
 *
 * @param client 已初始化的 MCP 客户端
 * @param definition 服务端返回的工具描述
 * @param policy 客户端风险评估
 */
class McpToolAdapter(
    private val client: McpClient,
    private val definition: McpToolDefinition,
    private val policy: McpRiskPolicy = McpRiskPolicy(),
) : Tool {

    /** 转换后的本地工具描述。 */
    override val spec: ToolSpec = ToolSpec(
        name = definition.name,
        description = definition.description,
        parameters = definition.inputSchema,
        risk = policy.riskFor(definition),
    )

    /** 通过 MCP tools/call 执行远程工具。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val result = client.callTool(definition.name, arguments)
        return ToolResult(content = result.content, isError = result.isError)
    }
}
