package com.leo.mcp

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/** MCP 消息传输层,stdio 和未来 HTTP 都实现这个接口。 */
interface McpTransport {
    /** 收到的一条 JSON-RPC 消息。 */
    val incoming: Flow<JsonObject>

    /** 发送一条 JSON-RPC 消息。 */
    suspend fun send(message: JsonObject)

    /** 关闭连接,释放流和后台任务。 */
    fun close()
}
