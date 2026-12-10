package com.leo.a2ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** 一个 surface 的数据模型,负责路径解析、动态绑定和少量内置函数。 */
class A2uiDataModel(
    /** 数据模型根对象。 */
    val root: JsonObject = JsonObject(emptyMap()),
) {

    /** 按 JSON Pointer 读取值,相对路径基于 scope 解析。 */
    fun get(path: String, scope: String? = null): JsonElement? =
        JsonPointers.get(root, JsonPointers.resolve(scope, path))

    /** 写入一个路径并返回新的数据模型,不修改原对象。 */
    fun withValue(path: String, value: JsonElement?): A2uiDataModel =
        A2uiDataModel(JsonPointers.set(root, path, value))

    /** 解析 Dynamic* 属性:字面量原样返回,path 取数据,FunctionCall 执行函数。 */
    fun resolve(raw: JsonElement?, scope: String? = null): JsonElement? {
        val obj = raw as? JsonObject ?: return raw
        val path = (obj["path"] as? JsonPrimitive)?.contentOrNull
        val call = (obj["call"] as? JsonPrimitive)?.contentOrNull
        return when {
            path != null -> get(path, scope)
            call != null -> evaluate(call, obj["args"] as? JsonObject ?: JsonObject(emptyMap()), scope)
            else -> raw
        }
    }

    /** 把动态值解析成适合直接显示的字符串。 */
    fun display(raw: JsonElement?, scope: String? = null): String = stringOf(resolve(raw, scope))

    /** 把元素转成字符串,对象和数组按 JSON 输出,保证跨端一致。 */
    fun stringOf(value: JsonElement?): String = when (value) {
        null, JsonNull -> ""
        is JsonPrimitive -> value.content
        else -> value.toString()
    }

    /** 只实现演示需要的函数;未知函数返回 null,由渲染端降级显示。 */
    private fun evaluate(name: String, args: JsonObject, scope: String?): JsonElement? = when (name) {
        "formatString" -> {
            val template = stringOf(resolve(args["value"], scope))
            JsonPrimitive(interpolate(template, scope))
        }

        "required" -> JsonPrimitive(isPresent(resolve(args["value"], scope)))
        "and" -> JsonPrimitive(boolList(args["values"], scope).all { it })
        "or" -> JsonPrimitive(boolList(args["values"], scope).any { it })
        "not" -> JsonPrimitive(!truthy(resolve(args["value"], scope)))
        else -> null
    }

    /** 把 ${...} 表达式替换成数据模型里的值,支持简单相对路径。 */
    private fun interpolate(template: String, scope: String?): String {
        // 用不可见字符暂存 \${,避免被当成表达式。
        val sentinel = "\u0000"
        val escaped = template.replace("\\\${", sentinel)
        val result = Regex("\\$\\{([^}]+)\\}").replace(escaped) { match ->
            stringOf(get(match.groupValues[1].trim(), scope))
        }
        return result.replace(sentinel, "\${")
    }

    /** 解析 values 数组里的每个布尔值。 */
    private fun boolList(raw: JsonElement?, scope: String?): List<Boolean> {
        val array = raw as? JsonArray ?: return emptyList()
        return array.map { truthy(resolve(it, scope)) }
    }

    /** 判断值是否非空,用于 required。 */
    private fun isPresent(value: JsonElement?): Boolean = when (value) {
        null, JsonNull -> false
        is JsonPrimitive -> value.content.isNotEmpty()
        is JsonArray -> value.isNotEmpty()
        is JsonObject -> value.isNotEmpty()
    }

    /** 宽松布尔转换,供 and/or/not 使用。 */
    private fun truthy(value: JsonElement?): Boolean = when (value) {
        null, JsonNull -> false
        is JsonPrimitive -> value.booleanOrNull ?: value.content.isNotEmpty()
        is JsonArray -> value.isNotEmpty()
        is JsonObject -> value.isNotEmpty()
    }
}

/** 便捷读取布尔值,非布尔或缺失时返回默认值。 */
fun JsonElement?.asBoolean(default: Boolean = false): Boolean =
    (this as? JsonPrimitive)?.booleanOrNull ?: default

/** 便捷读取数值,非数值或缺失时返回默认值。 */
fun JsonElement?.asDouble(default: Double = 0.0): Double =
    (this as? JsonPrimitive)?.doubleOrNull ?: default
