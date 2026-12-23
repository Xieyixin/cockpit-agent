package com.leo.a2ui

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.time.Instant

/** 从组件定义构造回传给 Agent 的 action。 */
object A2uiActions {

    /** 读取 Button 的 action.event,解析 context 里的数据绑定。 */
    fun fromComponent(
        /** 触发动作的组件。 */
        component: A2uiComponent,
        /** 动作来源表面 ID。 */
        surfaceId: String,
        /** 用于解析 context 的数据模型。 */
        dataModel: A2uiDataModel,
        /** 当前列表作用域,根作用域传 null。 */
        scope: String? = null,
        /** 便于测试注入的时间戳。 */
        timestamp: String = Instant.now().toString(),
    ): A2uiAction? {
        val action = component.properties["action"] as? JsonObject ?: return null
        val event = action["event"] as? JsonObject ?: return null
        val name = (event["name"] as? JsonPrimitive)?.contentOrNull ?: return null
        val rawContext = event["context"] as? JsonObject ?: JsonObject(emptyMap())

        val context = buildJsonObject {
            rawContext.forEach { (key, rawValue) ->
                put(key, dataModel.resolve(rawValue, scope) ?: JsonNull)
            }
        }

        return A2uiAction(
            name = name,
            surfaceId = surfaceId,
            sourceComponentId = component.id,
            timestamp = timestamp,
            context = context,
        )
    }

    /** 读取 Button 的 action.functionCall,解析 args 里的数据绑定。 */
    fun functionCallFrom(
        /** 触发动作的组件。 */
        component: A2uiComponent,
        /** 用于解析 args 的数据模型。 */
        dataModel: A2uiDataModel,
        /** 当前列表作用域,根作用域传 null。 */
        scope: String? = null,
    ): A2uiFunctionCall? {
        val action = component.properties["action"] as? JsonObject ?: return null
        val functionCall = action["functionCall"] as? JsonObject ?: return null
        val name = (functionCall["call"] as? JsonPrimitive)?.contentOrNull ?: return null
        val rawArgs = functionCall["args"] as? JsonObject ?: JsonObject(emptyMap())

        val args = buildJsonObject {
            rawArgs.forEach { (key, rawValue) ->
                put(key, dataModel.resolve(rawValue, scope) ?: JsonNull)
            }
        }

        return A2uiFunctionCall(
            name = name,
            sourceComponentId = component.id,
            args = args,
        )
    }
}
