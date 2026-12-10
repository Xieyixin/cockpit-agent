package com.leo.mcp

import kotlinx.serialization.json.JsonObject

/** 当前实现的 MCP 协议版本。 */
const val MCP_PROTOCOL_VERSION = "2025-06-18"

/** MCP 服务端返回的工具描述。 */
data class McpToolDefinition(
    /** 工具名。 */
    val name: String,
    /** 工具用途。 */
    val description: String,
    /** 参数 JSON Schema。 */
    val inputSchema: JsonObject,
    /** MCP 原生行为提示,例如只读、破坏性。 */
    val annotations: McpToolAnnotations? = null,
    /** 服务端附加元数据,客户端不应盲信。 */
    val meta: JsonObject? = null,
)

/** MCP 工具行为提示。 */
data class McpToolAnnotations(
    /** 是否只读。 */
    val readOnlyHint: Boolean? = null,
    /** 是否可能造成破坏性修改。 */
    val destructiveHint: Boolean? = null,
    /** 是否幂等。 */
    val idempotentHint: Boolean? = null,
    /** 是否访问外部世界。 */
    val openWorldHint: Boolean? = null,
)

/** 一次 MCP 工具调用结果。 */
data class McpCallResult(
    /** 拼接后的文本内容。 */
    val content: String,
    /** 服务端是否标记为失败。 */
    val isError: Boolean,
)

/** MCP / JSON-RPC 错误。 */
class McpException(
    /** JSON-RPC 错误码。 */
    val code: Int,
    message: String,
) : RuntimeException(message)
