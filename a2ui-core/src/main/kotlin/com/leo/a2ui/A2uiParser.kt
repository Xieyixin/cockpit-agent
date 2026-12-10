package com.leo.a2ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 把 A2UI JSONL 流解析成强类型消息。 */
object A2uiParser {

    /** 本解析器认识的四种消息键。 */
    private val messageKeys = listOf(
        "createSurface",
        "updateComponents",
        "updateDataModel",
        "deleteSurface",
    )

    /** 解析一整段 JSONL,忽略空行和 // 注释行。 */
    fun parseJsonl(text: String): List<A2uiMessage> {
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("//") }
            .mapIndexed { index, line ->
                try {
                    parseLine(line)
                } catch (error: A2uiException) {
                    throw A2uiException("第 ${index + 1} 行:${error.message}")
                }
            }
            .toList()
    }

    /** 解析单条 JSON 消息;格式不合法时抛出 A2uiException。 */
    fun parseLine(line: String): A2uiMessage {
        val element = try {
            Json.parseToJsonElement(line)
        } catch (error: Exception) {
            throw A2uiException("不是合法 JSON:${error.message}")
        }
        val root = element as? JsonObject ?: throw A2uiException("消息必须是 JSON 对象")
        val present = messageKeys.filter { root.containsKey(it) }
        if (present.size != 1) {
            throw A2uiException(
                "消息必须且只能包含一种类型,当前为 ${if (present.isEmpty()) "空" else present.joinToString()}",
            )
        }

        return when (present.single()) {
            "createSurface" -> parseCreateSurface(root.obj("createSurface"))
            "updateComponents" -> parseUpdateComponents(root.obj("updateComponents"))
            "updateDataModel" -> parseUpdateDataModel(root.obj("updateDataModel"))
            else -> parseDeleteSurface(root.obj("deleteSurface"))
        }
    }

    /** 解析 createSurface。 */
    private fun parseCreateSurface(body: JsonObject): A2uiMessage.CreateSurface {
        val surfaceId = body.string("surfaceId") ?: throw A2uiException("createSurface 缺少 surfaceId")
        val catalogId = body.string("catalogId") ?: ""
        val theme = (body["theme"] as? JsonObject)
            ?.mapValues { (_, value) -> (value as? JsonPrimitive)?.contentOrNull.orEmpty() }
            .orEmpty()
        val sendDataModel = body.boolean("sendDataModel") ?: false
        return A2uiMessage.CreateSurface(surfaceId, catalogId, theme, sendDataModel)
    }

    /** 解析 updateComponents。 */
    private fun parseUpdateComponents(body: JsonObject): A2uiMessage.UpdateComponents {
        val surfaceId = body.string("surfaceId")
            ?: throw A2uiException("updateComponents 缺少 surfaceId")
        val rawComponents = body["components"] as? JsonArray
            ?: throw A2uiException("updateComponents 缺少 components 数组")
        val components = rawComponents.mapIndexed { index, raw ->
            val obj = raw as? JsonObject
                ?: throw A2uiException("components[$index] 必须是对象")
            val id = obj.string("id")
                ?: throw A2uiException("components[$index] 缺少 id")
            val type = obj.string("component")
                ?: throw A2uiException("components[$index] 缺少 component 类型")
            val properties = obj.filterKeys { it != "id" && it != "component" }
            A2uiComponent(id = id, type = type, properties = properties)
        }
        return A2uiMessage.UpdateComponents(surfaceId, components)
    }

    /** 解析 updateDataModel;value 缺省表示删除路径。 */
    private fun parseUpdateDataModel(body: JsonObject): A2uiMessage.UpdateDataModel {
        val surfaceId = body.string("surfaceId")
            ?: throw A2uiException("updateDataModel 缺少 surfaceId")
        val path = body.string("path")
        val value: JsonElement? = body["value"]
        return A2uiMessage.UpdateDataModel(surfaceId, path, value)
    }

    /** 解析 deleteSurface。 */
    private fun parseDeleteSurface(body: JsonObject): A2uiMessage.DeleteSurface {
        val surfaceId = body.string("surfaceId")
            ?: throw A2uiException("deleteSurface 缺少 surfaceId")
        return A2uiMessage.DeleteSurface(surfaceId)
    }

    /** 取出消息体对象,缺失或类型错误时抛出异常。 */
    private fun JsonObject.obj(key: String): JsonObject =
        this[key] as? JsonObject ?: throw A2uiException("$key 必须是对象")

    /** 读取字符串字段。 */
    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    /** 读取布尔字段。 */
    private fun JsonObject.boolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
}
