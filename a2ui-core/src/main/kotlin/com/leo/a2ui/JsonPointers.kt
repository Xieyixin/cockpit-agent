package com.leo.a2ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** RFC 6901 JSON Pointer 的读取、写入和相对路径拼接,A2UI 数据绑定依赖它。 */
object JsonPointers {

    /** 把 scope 与相对路径拼成绝对路径;以 / 开头的路径原样返回。 */
    fun resolve(scope: String?, path: String): String {
        if (path.startsWith("/")) return path
        val base = scope?.trimEnd('/').orEmpty()
        return if (base.isEmpty()) "/$path" else "$base/$path"
    }

    /** 按路径读取值,路径不存在或数组下标非法时返回 null。 */
    fun get(root: JsonElement, path: String): JsonElement? {
        if (path.isBlank() || path == "/") return root
        var current: JsonElement = root
        for (token in tokenize(path)) {
            current = when (val node = current) {
                is JsonObject -> node[token] ?: return null
                is JsonArray -> token.toIntOrNull()?.let { node.getOrNull(it) } ?: return null
                else -> return null
            }
        }
        return current
    }

    /** 在路径上写入值,返回新的根对象;value 为 null 表示删除该路径。 */
    fun set(root: JsonObject, path: String, value: JsonElement?): JsonObject {
        val tokens = tokenize(path)
        if (tokens.isEmpty()) {
            return when (value) {
                null, JsonNull -> JsonObject(emptyMap())
                is JsonObject -> value
                else -> throw A2uiException("数据模型根节点必须是 JSON 对象")
            }
        }
        return setIn(root, tokens, 0, value) as? JsonObject
            ?: throw A2uiException("数据模型根节点必须是 JSON 对象")
    }

    /** 把路径切成解码后的 token 列表。 */
    private fun tokenize(path: String): List<String> {
        if (path.isBlank() || path == "/") return emptyList()
        return path.trimStart('/').split('/').map { token ->
            token.replace("~1", "/").replace("~0", "~")
        }
    }

    /** 在 JSON 树中递归写入,必要时创建中间对象或补齐数组。 */
    private fun setIn(
        current: JsonElement,
        tokens: List<String>,
        index: Int,
        value: JsonElement?,
    ): JsonElement {
        val token = tokens[index]
        val isLast = index == tokens.lastIndex

        return when (current) {
            is JsonObject -> {
                val map = current.toMutableMap()
                if (isLast) {
                    if (value == null) map.remove(token) else map[token] = value
                } else {
                    val child = map[token] ?: JsonObject(emptyMap())
                    map[token] = setIn(child, tokens, index + 1, value)
                }
                JsonObject(map)
            }

            is JsonArray -> {
                val arrayIndex = token.toIntOrNull()
                    ?: throw A2uiException("数组路径片段必须是数字:$token")
                val list = current.toMutableList()
                while (list.size <= arrayIndex) list.add(JsonNull)
                if (isLast) {
                    if (value == null) list[arrayIndex] = JsonNull else list[arrayIndex] = value
                } else {
                    val child = list[arrayIndex].takeUnless { it is JsonNull }
                        ?: JsonObject(emptyMap())
                    list[arrayIndex] = setIn(child, tokens, index + 1, value)
                }
                JsonArray(list)
            }

            else -> {
                // 标量挡在中间路径上时,用对象覆盖它继续向下构造。
                setIn(JsonObject(emptyMap()), tokens, index, value)
            }
        }
    }
}
