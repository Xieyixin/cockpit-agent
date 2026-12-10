package com.leo.mcp.server

import com.leo.agent.core.tool.CalendarTool
import com.leo.agent.core.tool.CarStatusTool
import com.leo.agent.core.tool.ClimateTool
import com.leo.agent.core.tool.MockCarState
import com.leo.agent.core.tool.ToolRegistry
import com.leo.agent.core.tool.WeatherTool
import com.leo.agent.core.tool.WindowTool
import com.leo.mcp.McpServer
import com.leo.mcp.StdioMcpTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking

/** 独立 MCP Server 入口,通过 stdio 暴露模拟车控工具。 */
fun main() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val car = MockCarState()
    val registry = ToolRegistry().registerAll(
        CarStatusTool(car),
        ClimateTool(car),
        WindowTool(car),
        WeatherTool(),
        CalendarTool(),
    )

    val transport = StdioMcpTransport(System.`in`, System.out, scope)
    val server = McpServer(registry, scope)
    server.start(transport)

    // 保持进程存活,直到 stdin 关闭或被终止。
    runBlocking { awaitCancellation() }
}
