package com.leo.mcp

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 最小 MCP 客户端:负责 initialize 握手、tools/list 和 tools/call。
 *
 * @param transport 消息传输层
 * @param scope 接收响应的后台协程所在 scope
 * @param requestTimeoutMs 单次请求超时
 */
class McpClient(
    private val transport: McpTransport,
    scope: CoroutineScope,
    private val requestTimeoutMs: Long = 15_000,
) {

    /** 递增的 JSON-RPC 请求 ID。 */
    private val nextId = AtomicLong(1)

    /** 等待响应的请求。 */
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JsonObject>>()

    /** 持续读取服务端响应的任务。 */
    private val collector: Job = scope.launch(Dispatchers.IO) {
        transport.incoming.collect { message -> dispatch(message) }
    }

    /** 是否已完成 initialize 握手。 */
    var isInitialized: Boolean = false
        private set

    /** 完成 MCP 握手,并发送 initialized 通知。 */
    suspend fun initialize(
        clientName: String = "cockpit-agent",
        clientVersion: String = "0.2.0",
    ) {
        request(
            method = "initialize",
            params = buildJsonObject {
                put("protocolVersion", MCP_PROTOCOL_VERSION)
                put("capabilities", buildJsonObject {})
                put(
                    "clientInfo",
                    buildJsonObject {
                        put("name", clientName)
                        put("version", clientVersion)
                    },
                )
            },
        )
        transport.send(notification("notifications/initialized"))
        isInitialized = true
    }

    /** 拉取服务端工具列表。 */
    suspend fun listTools(): List<McpToolDefinition> {
        val result = request("tools/list", buildJsonObject {})
        val tools = result["tools"]?.jsonArray ?: return emptyList()

        return tools.mapNotNull { element ->
            val obj = element.jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null

            McpToolDefinition(
                name = name,
                description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                inputSchema = obj["inputSchema"]?.jsonObject
                    ?: buildJsonObject { put("type", "object") },
                annotations = obj["annotations"]?.jsonObject?.toAnnotations(),
                meta = obj["_meta"]?.jsonObject,
            )
        }
    }

    /** 调用一个远程工具。 */
    suspend fun callTool(name: String, arguments: JsonObject): McpCallResult {
        val result = request(
            method = "tools/call",
            params = buildJsonObject {
                put("name", name)
                put("arguments", arguments)
            },
        )

        val isError = result["isError"]?.jsonPrimitive?.booleanOrNull ?: false
        val content = result["content"]?.jsonArray
            ?.mapNotNull { block ->
                val obj = block.jsonObject
                if (obj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                    obj["text"]?.jsonPrimitive?.contentOrNull
                } else {
                    null
                }
            }
            ?.joinToString("\n")
            .orEmpty()

        return McpCallResult(content = content, isError = isError)
    }

    /** 发送请求并等待同 ID 的响应。 */
    private suspend fun request(method: String, params: JsonObject): JsonObject {
        val id = nextId.getAndIncrement()
        val deferred = CompletableDeferred<JsonObject>()
        pending[id] = deferred

        val message = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }

        return try {
            transport.send(message)
            withTimeout(requestTimeoutMs) { deferred.await() }
        } finally {
            pending.remove(id)
        }
    }

    /** 把服务端消息分发给等待中的请求。 */
    private fun dispatch(message: JsonObject) {
        val id = message["id"]?.jsonPrimitive?.longOrNull ?: return
        val deferred = pending.remove(id) ?: return

        val error = message["error"]?.jsonObject
        if (error != null) {
            val code = error["code"]?.jsonPrimitive?.intOrNull ?: -32603
            val text = error["message"]?.jsonPrimitive?.contentOrNull ?: "MCP error"
            deferred.completeExceptionally(McpException(code, text))
        } else {
            deferred.complete(message["result"]?.jsonObject ?: buildJsonObject {})
        }
    }

    /** 构造一条 JSON-RPC 通知。 */
    private fun notification(method: String): JsonObject = buildJsonObject {
        put("jsonrpc", "2.0")
        put("method", method)
    }

    /** 关闭接收任务、传输层和所有挂起请求。 */
    fun close() {
        collector.cancel()
        transport.close()
        pending.values.forEach { it.cancel() }
        pending.clear()
    }
}

/** 把 MCP annotations 转成 Kotlin 对象。 */
private fun JsonObject.toAnnotations(): McpToolAnnotations = McpToolAnnotations(
    readOnlyHint = this["readOnlyHint"]?.jsonPrimitive?.booleanOrNull,
    destructiveHint = this["destructiveHint"]?.jsonPrimitive?.booleanOrNull,
    idempotentHint = this["idempotentHint"]?.jsonPrimitive?.booleanOrNull,
    openWorldHint = this["openWorldHint"]?.jsonPrimitive?.booleanOrNull,
)
