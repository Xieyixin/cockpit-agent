package com.leo.a2ui

import kotlinx.serialization.json.JsonObject

/** 一个渲染表面的完整客户端状态:组件表加数据模型。 */
data class A2uiSurface(
    /** 表面唯一 ID。 */
    val surfaceId: String,
    /** 组件目录 ID。 */
    val catalogId: String = "",
    /** 主题参数,当前渲染端只做记录。 */
    val theme: Map<String, String> = emptyMap(),
    /** 动作回传时是否附带完整数据模型。 */
    val sendDataModel: Boolean = false,
    /** 扁平组件表,key 为组件 ID。 */
    val components: Map<String, A2uiComponent> = emptyMap(),
    /** 当前数据模型。 */
    val dataModel: A2uiDataModel = A2uiDataModel(),
) {
    /** 根组件,只有存在 id=root 时界面才会真正渲染。 */
    val root: A2uiComponent?
        get() = components["root"]

    /** 应用一条消息并返回新状态。 */
    fun apply(message: A2uiMessage): A2uiSurface = when (message) {
        is A2uiMessage.CreateSurface -> A2uiSurface(
            surfaceId = message.surfaceId,
            catalogId = message.catalogId,
            theme = message.theme,
            sendDataModel = message.sendDataModel,
        )

        is A2uiMessage.UpdateComponents -> {
            requireSurface(message.surfaceId)
            copy(components = components + message.components.associateBy { it.id })
        }

        is A2uiMessage.UpdateDataModel -> {
            requireSurface(message.surfaceId)
            val path = message.path
            if (path.isNullOrBlank() || path == "/") {
                val value = message.value
                when (value) {
                    null -> copy(dataModel = A2uiDataModel())
                    is JsonObject -> copy(dataModel = A2uiDataModel(value))
                    else -> throw A2uiException("updateDataModel 根节点必须是 JSON 对象")
                }
            } else {
                copy(dataModel = dataModel.withValue(path, message.value))
            }
        }

        is A2uiMessage.DeleteSurface -> throw A2uiException("deleteSurface 应由上层移除表面")
    }

    /** 校验消息目标确实是当前表面。 */
    private fun requireSurface(incoming: String) {
        if (incoming != surfaceId) {
            throw A2uiException("surfaceId 不匹配:当前 $surfaceId,消息 $incoming")
        }
    }
}
