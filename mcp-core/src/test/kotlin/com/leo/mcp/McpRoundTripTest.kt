package com.leo.mcp

import com.leo.agent.core.demo.Prompts
import com.leo.agent.core.loop.AgentEvent
import com.leo.agent.core.loop.AgentLoop
import com.leo.agent.core.loop.AgentSession
import com.leo.agent.core.loop.AutoApproveGate
import com.leo.agent.core.mock.MockLlmClient
import com.leo.agent.core.model.RiskLevel
import com.leo.agent.core.tool.CalendarTool
import com.leo.agent.core.tool.CarStatusTool
import com.leo.agent.core.tool.ClimateTool
import com.leo.agent.core.tool.MockCarState
import com.leo.agent.core.tool.ToolRegistry
import com.leo.agent.core.tool.WeatherTool
import com.leo.agent.core.tool.WindowTool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** MCP 客户端与服务端的协议往返测试。 */
class McpRoundTripTest {

    /** 创建一对通过管道相连的客户端/服务端传输层。 */
    private fun transports(scope: CoroutineScope): Pair<McpTransport, McpTransport> {
        val clientToServerOut = PipedOutputStream()
        val serverIn = PipedInputStream(clientToServerOut, 64 * 1024)
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 64 * 1024)

        val clientTransport = StdioMcpTransport(clientIn, clientToServerOut, scope)
        val serverTransport = StdioMcpTransport(serverIn, serverToClientOut, scope)
        return clientTransport to serverTransport
    }

    /** 完成握手、工具发现和一次车况调用。 */
    @Test
    fun `client lists and calls tools over mcp`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val (clientTransport, serverTransport) = transports(scope)

        val car = MockCarState()
        val server = McpServer(
            ToolRegistry().registerAll(
                CarStatusTool(car),
                ClimateTool(car),
                WindowTool(car),
                WeatherTool(),
                CalendarTool(),
            ),
            scope,
        )
        server.start(serverTransport)

        val client = McpClient(clientTransport, scope)

        try {
            withTimeout(5_000) {
                client.initialize()
                val tools = client.listTools()

                assertTrue(tools.any { it.name == "car_status" })
                assertTrue(
                    tools.first { it.name == "car_status" }.annotations?.readOnlyHint == true,
                )

                val status = client.callTool("car_status", buildJsonObject {})
                assertFalse(status.isError)
                assertTrue(status.content.contains("speed_kmh"))
            }
        } finally {
            client.close()
            server.close()
            scope.cancel()
        }
    }

    /** 客户端显式覆盖的风险等级优先于服务端 annotations。 */
    @Test
    fun `client risk policy overrides server hints`() {
        val definition = McpToolDefinition(
            name = "window_control",
            description = "控制车窗",
            inputSchema = buildJsonObject { put("type", "object") },
            annotations = McpToolAnnotations(destructiveHint = true),
        )
        val policy = McpRiskPolicy(mapOf("window_control" to RiskLevel.SAFETY_CRITICAL))

        assertEquals(RiskLevel.SAFETY_CRITICAL, policy.riskFor(definition))
    }

    /** 未在本地白名单里的新工具,默认按不可逆处理。 */
    @Test
    fun `unknown tools require confirmation by default`() {
        val definition = McpToolDefinition(
            name = "new_tool",
            description = "",
            inputSchema = buildJsonObject { put("type", "object") },
        )

        assertEquals(RiskLevel.IRREVERSIBLE, McpRiskPolicy().riskFor(definition))
    }

    /** 完整链路:AgentLoop 通过 MCP 发现并调用工具,完成一次出行规划。 */
    @Test
    fun `agent loop runs demo flow through mcp tools`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val (clientTransport, serverTransport) = transports(scope)

        val car = MockCarState()
        val server = McpServer(
            ToolRegistry().registerAll(
                CarStatusTool(car),
                ClimateTool(car),
                WindowTool(car),
                WeatherTool(),
                CalendarTool(),
            ),
            scope,
        )
        server.start(serverTransport)

        val client = McpClient(clientTransport, scope)

        try {
            withTimeout(10_000) {
                client.initialize()
                val definitions = client.listTools()

                val policy = McpRiskPolicy(
                    overrides = mapOf(
                        "car_status" to RiskLevel.READ,
                        "get_weather" to RiskLevel.READ,
                        "climate_set" to RiskLevel.REVERSIBLE,
                        "window_control" to RiskLevel.SAFETY_CRITICAL,
                        "calendar_create" to RiskLevel.IRREVERSIBLE,
                    ),
                )
                val registry = ToolRegistry()
                definitions.forEach { definition ->
                    registry.register(McpToolAdapter(client, definition, policy))
                }

                val loop = AgentLoop(
                    llm = MockLlmClient(stepDelayMs = 0, tokenDelayMs = 0),
                    tools = registry,
                    approvalGate = AutoApproveGate,
                )

                val events = mutableListOf<AgentEvent>()
                loop.run(
                    AgentSession(Prompts.COCKPIT),
                    "明早送孩子上学，然后去机场",
                ).collect { events += it }

                assertTrue(
                    events.any {
                        it is AgentEvent.ToolFinished &&
                            it.call.name == "car_status" &&
                            !it.result.isError
                    },
                )
                assertTrue(
                    events.any {
                        it is AgentEvent.ApprovalRequested &&
                            it.spec.name == "calendar_create"
                    },
                )
                assertTrue(events.last() is AgentEvent.Completed)
            }
        } finally {
            client.close()
            server.close()
            scope.cancel()
        }
    }
}
