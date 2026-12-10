package com.leo.mcp

import com.leo.agent.core.model.RiskLevel
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.tool.ToolRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 最小 MCP 服务端:处理 initialize、tools/list、tools/call 和 ping。
 *
 * @param registry 服务端实际执行的工具
 * @param scope 处理请求的后台协程所在 scope
 * @param serverName 服务端名称
 * @param serverVersion 服务端版本
 */
class McpServer(
    private val registry: ToolRegistry,
    private val scope: CoroutineScope,
    private val serverName: String = "cockpit-mock-car",
    private val serverVersion: String = "0.2.0",
) {

    /** 正在运行的处理器任务。 */
    private val jobs = CopyOnWriteArrayList<Job>()

    /** 当前连接的传输层。 */
    private var transport: McpTransport? = null

    /** 开始监听一个传输层。 */
    fun start(transport: McpTransport) {
        if (this.transport != null) return
        this.transport = transport

        jobs += scope.launch(Dispatchers.IO) {
            transport.incoming.collect { message -> handle(message, transport) }
        }
    }

    /** 停止监听并关闭传输层。 */
    fun close() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        transport?.close()
        transport = null
    }

    /** 处理一条 JSON-RPC 消息。 */
    private suspend fun handle(message: JsonObject, transport: McpTransport) {
        val method = message["method"]?.jsonPrimitive?.contentOrNull ?: return
        val id = message["id"] ?: return
        val params = message["params"]?.jsonObject ?: buildJsonObject {}

        when (method) {
            "initialize" -> respond(transport, id, initializeResult())
            "tools/list" -> respond(transport, id, toolsListResult())
            "ping" -> respond(transport, id, buildJsonObject {})
            "tools/call" -> scope.launch(Dispatchers.IO) {
                val response = try {
                    resultResponse(id, callTool(params))
                } catch (error: McpException) {
                    errorResponse(id, error.code, error.message ?: "MCP error")
                } catch (error: Exception) {
                    errorResponse(id, -32603, error.message ?: "Internal error")
                }
                transport.send(response)
            }

            else -> respondError(transport, id, -32601, "Method not found: $method")
        }
    }

    /** initialize 的返回内容。 */
    private fun initializeResult(): JsonObject = buildJsonObject {
        put("protocolVersion", MCP_PROTOCOL_VERSION)
        putJsonObject("capabilities") {
            putJsonObject("tools") {
                put("listChanged", false)
            }
        }
        putJsonObject("serverInfo") {
            put("name", serverName)
            put("version", serverVersion)
        }
    }

    /** tools/list 的返回内容,把风险等级同时写进 annotations 和 _meta。 */
    private fun toolsListResult(): JsonObject = buildJsonObject {
        putJsonArray("tools") {
            registry.specs().forEach { spec ->
                addJsonObject {
                    put("name", spec.name)
                    put("description", spec.description)
                    put("inputSchema", spec.parameters)
                    putJsonObject("annotations") {
                        put("readOnlyHint", spec.risk == RiskLevel.READ)
                        put("destructiveHint", spec.risk >= RiskLevel.IRREVERSIBLE)
                        put("idempotentHint", spec.risk == RiskLevel.READ)
                        put("openWorldHint", false)
                    }
                    putJsonObject("_meta") {
                        put("risk", spec.risk.name.lowercase())
                    }
                }
            }
        }
    }

    /** 执行一次工具调用,工具异常转成 isError 结果。 */
    private suspend fun callTool(params: JsonObject): JsonObject {
        val name = params["name"]?.jsonPrimitive?.contentOrNull
            ?: throw McpException(-32602, "Missing tool name")
        val arguments = params["arguments"]?.jsonObject ?: buildJsonObject {}
        val tool = registry.get(name)
            ?: throw McpException(-32602, "Unknown tool: $name")

        val result = try {
            tool.execute(arguments)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            ToolResult(
                content = "Tool failed: ${error.message ?: "unknown error"}",
                isError = true,
            )
        }

        return buildJsonObject {
            putJsonArray("content") {
                addJsonObject {
                    put("type", "text")
                    put("text", result.content)
                }
            }
            put("isError", result.isError)
        }
    }

    /** 发送成功响应。 */
    private suspend fun respond(transport: McpTransport, id: JsonElement, result: JsonObject) {
        transport.send(resultResponse(id, result))
    }

    /** 发送错误响应。 */
    private suspend fun respondError(
        transport: McpTransport,
        id: JsonElement,
        code: Int,
        message: String,
    ) {
        transport.send(errorResponse(id, code, message))
    }

    /** 构造成功响应。 */
    private fun resultResponse(id: JsonElement, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    /** 构造 JSON-RPC 错误响应。 */
    private fun errorResponse(id: JsonElement, code: Int, message: String): JsonObject =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            putJsonObject("error") {
                put("code", code)
                put("message", message)
            }
        }
}
