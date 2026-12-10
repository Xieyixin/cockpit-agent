package com.leo.cockpitagent.agent

import com.leo.agent.core.loop.AgentLoop
import com.leo.agent.core.loop.ApprovalGate
import com.leo.agent.core.mock.MockLlmClient
import com.leo.agent.core.model.RiskLevel
import com.leo.agent.core.tool.CalendarTool
import com.leo.agent.core.tool.CarStatusTool
import com.leo.agent.core.tool.ClimateTool
import com.leo.agent.core.tool.MockCarState
import com.leo.agent.core.tool.ToolRegistry
import com.leo.agent.core.tool.WeatherTool
import com.leo.agent.core.tool.WindowTool
import com.leo.mcp.McpClient
import com.leo.mcp.McpRiskPolicy
import com.leo.mcp.McpServer
import com.leo.mcp.McpToolAdapter
import com.leo.mcp.StdioMcpTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.PipedInputStream
import java.io.PipedOutputStream

/**
 * App 侧的 MCP 运行时:进程内启动 MCP Server,客户端通过 stdio 管道走完整协议。
 *
 * 真实部署时把进程内 Server 换成远程 MCP Server 即可,AgentLoop 和 UI 不用改。
 */
class McpAgentRuntime private constructor(
    /** 组装好的 Agent 循环。 */
    val loop: AgentLoop,
    /** 服务端持有的模拟车辆状态。 */
    val car: MockCarState,
    /** 客户端注册表,里面是 MCP 工具的本地适配器。 */
    val registry: ToolRegistry,
    /** MCP 客户端,用于关闭连接。 */
    private val client: McpClient,
    /** 进程内 MCP 服务端,用于关闭连接。 */
    private val server: McpServer,
    /** 传输层和客户端共用的后台 scope。 */
    private val scope: CoroutineScope,
) {

    /** 当前通过 MCP 发现的工具数量。 */
    val toolCount: Int
        get() = registry.specs().size

    /** 关闭客户端、服务端和后台协程。 */
    fun close() {
        client.close()
        server.close()
        scope.cancel()
    }

    companion object {
        /** 管道缓冲区大小,避免大结果阻塞。 */
        private const val PIPE_BUFFER = 64 * 1024

        /** 启动进程内 MCP 服务端,完成握手和工具发现后返回运行时。 */
        suspend fun connect(approvalGate: ApprovalGate): McpAgentRuntime {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            var server: McpServer? = null
            var client: McpClient? = null

            try {
                // 双向管道:客户端输出 -> 服务端输入,服务端输出 -> 客户端输入。
                val clientToServerOut = PipedOutputStream()
                val serverIn = PipedInputStream(clientToServerOut, PIPE_BUFFER)
                val serverToClientOut = PipedOutputStream()
                val clientIn = PipedInputStream(serverToClientOut, PIPE_BUFFER)

                val serverTransport = StdioMcpTransport(serverIn, serverToClientOut, scope)
                val clientTransport = StdioMcpTransport(clientIn, clientToServerOut, scope)

                // 服务端持有真实工具实现。
                val car = MockCarState()
                val serverRegistry = ToolRegistry().registerAll(
                    CarStatusTool(car),
                    ClimateTool(car),
                    WindowTool(car),
                    WeatherTool(),
                    CalendarTool(),
                )

                val mcpServer = McpServer(serverRegistry, scope)
                server = mcpServer
                mcpServer.start(serverTransport)

                // 客户端走标准 MCP 握手、工具发现和调用。
                val mcpClient = McpClient(clientTransport, scope)
                client = mcpClient
                mcpClient.initialize()

                val definitions = mcpClient.listTools()

                // 风险策略留在客户端:已知道具用本地白名单,未知工具默认要确认。
                val policy = McpRiskPolicy(
                    overrides = mapOf(
                        "car_status" to RiskLevel.READ,
                        "get_weather" to RiskLevel.READ,
                        "climate_set" to RiskLevel.REVERSIBLE,
                        "window_control" to RiskLevel.SAFETY_CRITICAL,
                        "calendar_create" to RiskLevel.IRREVERSIBLE,
                    ),
                )
                val clientRegistry = ToolRegistry()
                definitions.forEach { definition ->
                    clientRegistry.register(McpToolAdapter(mcpClient, definition, policy))
                }

                return McpAgentRuntime(
                    loop = AgentLoop(MockLlmClient(), clientRegistry, approvalGate),
                    car = car,
                    registry = clientRegistry,
                    client = mcpClient,
                    server = mcpServer,
                    scope = scope,
                )
            } catch (error: Exception) {
                client?.close()
                server?.close()
                scope.cancel()
                throw error
            }
        }
    }
}
