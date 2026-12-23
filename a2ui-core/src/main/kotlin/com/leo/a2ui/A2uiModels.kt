package com.leo.a2ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** 本模块实现的 A2UI 协议版本,与官方 Android 渲染器当前版本保持一致。 */
const val A2UI_VERSION = "v0.9.1"

/** A2UI 消息格式或状态错误。 */
class A2uiException(message: String) : Exception(message)

/** Agent 发给渲染端的四类消息。 */
sealed interface A2uiMessage {
    /** 创建一个新的渲染表面。 */
    data class CreateSurface(
        /** 表面唯一 ID。 */
        val surfaceId: String,
        /** 组件目录 ID,用于约定可用组件集合。 */
        val catalogId: String,
        /** 可选主题参数。 */
        val theme: Map<String, String> = emptyMap(),
        /** 是否在动作回传时附带完整数据模型。 */
        val sendDataModel: Boolean = false,
    ) : A2uiMessage

    /** 新增或更新扁平组件列表。 */
    data class UpdateComponents(
        /** 目标表面 ID。 */
        val surfaceId: String,
        /** 组件定义列表。 */
        val components: List<A2uiComponent>,
    ) : A2uiMessage

    /** 更新数据模型中的某个路径。 */
    data class UpdateDataModel(
        /** 目标表面 ID。 */
        val surfaceId: String,
        /** JSON Pointer 路径,空表示替换整个数据模型。 */
        val path: String? = null,
        /** 新值,缺省表示删除该路径。 */
        val value: JsonElement? = null,
    ) : A2uiMessage

    /** 删除表面及其所有组件和数据。 */
    data class DeleteSurface(
        /** 目标表面 ID。 */
        val surfaceId: String,
    ) : A2uiMessage
}

/** 单个组件定义:类型标识加原始属性 JSON。 */
data class A2uiComponent(
    /** 组件实例唯一 ID。 */
    val id: String,
    /** 组件类型,例如 Text、Button、Column。 */
    val type: String,
    /** 除 id/component 外的原始属性。 */
    val properties: Map<String, JsonElement> = emptyMap(),
) {
    /** 读取字符串属性,缺失或不是标量时返回 null。 */
    fun string(name: String): String? = (properties[name] as? JsonPrimitive)?.contentOrNull

    /** 读取数值属性,缺失或格式错误时返回 null。 */
    fun number(name: String): Double? = string(name)?.toDoubleOrNull()

    /** 读取布尔属性,缺失或格式错误时返回 null。 */
    fun boolean(name: String): Boolean? = string(name)?.toBooleanStrictOrNull()

    /** 读取静态子组件 ID 列表;模板形式返回空列表。 */
    fun childIds(): List<String> {
        val raw = properties["children"] as? JsonArray ?: return emptyList()
        return raw.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }
}

/** 渲染端本地函数调用,只执行 host 白名单里的函数,不发给 Agent。 */
data class A2uiFunctionCall(
    /** 本地函数名,例如 applyClimate。 */
    val name: String,
    /** 触发动作的组件 ID。 */
    val sourceComponentId: String,
    /** 已解析的数据绑定参数。 */
    val args: JsonObject = JsonObject(emptyMap()),
) {
    /** 转成便于日志展示的 JSON。 */
    fun toJson(): JsonObject = buildJsonObject {
        put(
            "functionCall",
            buildJsonObject {
                put("call", name)
                put("sourceComponentId", sourceComponentId)
                put("args", args)
            },
        )
    }
}

/** 渲染端回传给 Agent 的用户动作。 */
data class A2uiAction(
    /** 动作名,例如 applyClimate。 */
    val name: String,
    /** 动作来源表面 ID。 */
    val surfaceId: String,
    /** 触发动作的组件 ID。 */
    val sourceComponentId: String,
    /** ISO 8601 时间戳。 */
    val timestamp: String,
    /** 已解析的数据绑定上下文。 */
    val context: JsonObject = JsonObject(emptyMap()),
) {
    /** 转成协议规定的 action 消息 JSON。 */
    fun toJson(): JsonObject = buildJsonObject {
        put("version", A2UI_VERSION)
        put(
            "action",
            buildJsonObject {
                put("name", name)
                put("surfaceId", surfaceId)
                put("sourceComponentId", sourceComponentId)
                put("timestamp", timestamp)
                put("context", context)
            },
        )
    }
}
