package com.leo.cockpitagent.a2ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 本地函数声明:名称、用途和参数 Schema,是注入 Agent 提示词的契约。 */
data class LocalFunctionSpec(
    /** 函数名,必须与渲染端白名单一致。 */
    val name: String,
    /** 给模型看的用途说明。 */
    val description: String,
    /** 参数 JSON Schema,用于约束模型生成的 args。 */
    val parameters: JsonObject,
)

/** 车控本地函数目录:声明与执行白名单的唯一契约来源。 */
object LocalFunctionCatalog {

    /** 无参数函数的空 Schema。 */
    private fun noArgs(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {}
    }

    /** 当前允许模型使用的本地函数列表。 */
    val specs: List<LocalFunctionSpec> = listOf(
        LocalFunctionSpec(
            name = "applyClimate",
            description = "应用空调目标温度与座椅加热状态；温度越界会被夹到 16-30°C。",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("temperature") {
                        put("type", "integer")
                        put("description", "目标温度，16-30 摄氏度")
                        put("minimum", 16)
                        put("maximum", 30)
                    }
                    putJsonObject("seatHeating") {
                        put("type", "boolean")
                        put("description", "是否开启座椅加热")
                    }
                }
                put("required", buildJsonArray { add("temperature"); add("seatHeating") })
            },
        ),
        LocalFunctionSpec(
            name = "dismiss",
            description = "取消本次空调设置，不提交任何参数。",
            parameters = noArgs(),
        ),
    )

    /** 按名称查找声明,查不到返回 null。 */
    fun find(name: String): LocalFunctionSpec? = specs.firstOrNull { it.name == name }

    /** 组装成可注入 Agent 提示词的函数目录 JSON。 */
    fun toPromptJson(): JsonArray = buildJsonArray {
        specs.forEach { spec ->
            add(
                buildJsonObject {
                    put("name", spec.name)
                    put("description", spec.description)
                    put("parameters", spec.parameters)
                },
            )
        }
    }
}
