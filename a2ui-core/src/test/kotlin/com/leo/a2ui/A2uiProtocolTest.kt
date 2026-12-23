package com.leo.a2ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

/** A2UI 协议子集的核心行为测试。 */
class A2uiProtocolTest {

    /** 一段最小的车机空调界面消息流。 */
    private val demoStream = """
        {"version":"v0.9.1","createSurface":{"surfaceId":"climate","catalogId":"https://a2ui.org/specification/v0_9_1/catalogs/basic/catalog.json"}}
        {"version":"v0.9.1","updateComponents":{"surfaceId":"climate","components":[{"id":"root","component":"Column","children":["title","slider"]},{"id":"title","component":"Text","text":"空调控制"},{"id":"slider","component":"Slider","value":{"path":"/climate/temperature"},"min":16,"max":30,"step":1}]}}
        {"version":"v0.9.1","updateDataModel":{"surfaceId":"climate","path":"/climate","value":{"temperature":22,"seatHeating":false}}}
    """.trimIndent()

    /** JSONL 能按行解析成对应消息类型。 */
    @Test
    fun parsesJsonlMessages() {
        val messages = A2uiParser.parseJsonl(demoStream)

        assertEquals(3, messages.size)
        assertTrue(messages[0] is A2uiMessage.CreateSurface)
        assertTrue(messages[1] is A2uiMessage.UpdateComponents)
        assertTrue(messages[2] is A2uiMessage.UpdateDataModel)
    }

    /** 一条消息里出现两个类型键时应拒绝。 */
    @Test
    fun rejectsEnvelopeWithMultipleTypes() {
        val bad = """{"createSurface":{"surfaceId":"a"},"deleteSurface":{"surfaceId":"a"}}"""

        assertFailsWith<A2uiException> { A2uiParser.parseLine(bad) }
    }

    /** 组件和数据模型能按消息顺序累积。 */
    @Test
    fun appliesMessagesToSurface() {
        var surface: A2uiSurface? = null
        for (message in A2uiParser.parseJsonl(demoStream)) {
            surface = when (message) {
                is A2uiMessage.CreateSurface -> A2uiSurface(
                    surfaceId = message.surfaceId,
                    catalogId = message.catalogId,
                )

                is A2uiMessage.DeleteSurface -> null
                else -> surface!!.apply(message)
            }
        }

        val result = surface!!
        assertEquals("climate", result.surfaceId)
        assertEquals("Column", result.root?.type)
        assertEquals("空调控制", result.components["title"]?.string("text"))
        assertEquals(22.0, result.dataModel.get("/climate/temperature").asDouble())
    }

    /** 写入路径时自动创建中间对象,删除时移除键。 */
    @Test
    fun writesAndRemovesDataModelPaths() {
        val model = A2uiDataModel()
            .withValue("/climate/temperature", JsonPrimitive(24))
            .withValue("/climate/seatHeating", JsonPrimitive(true))

        assertEquals(24.0, model.get("/climate/temperature").asDouble())
        assertEquals(true, model.get("/climate/seatHeating").asBoolean())

        val removed = model.withValue("/climate/seatHeating", null)
        assertNull(removed.get("/climate/seatHeating"))
    }

    /** 相对路径在列表作用域内解析到对应元素。 */
    @Test
    fun resolvesRelativePathsInScope() {
        val model = A2uiDataModel(
            Json.parseToJsonElement(
                """{"presets":[{"name":"舒适"},{"name":"经济"}]}""",
            ) as JsonObject,
        )

        assertEquals(
            "经济",
            model.stringOf(model.get("name", "/presets/1")),
        )
        assertEquals("/presets/0/name", JsonPointers.resolve("/presets/0", "name"))
    }

    /** formatString 能把数据模型值插进文案。 */
    @Test
    fun evaluatesFormatString() {
        val model = A2uiDataModel(
            Json.parseToJsonElement("""{"climate":{"temperature":23}}""") as JsonObject,
        )
        val dynamic = Json.parseToJsonElement(
            """{"call":"formatString","args":{"value":"目标 ${'$'}{/climate/temperature}°C"}}""",
        )

        assertEquals("目标 23°C", model.display(dynamic))
    }

    /** Button 的 context 在动作触发时从数据模型取值。 */
    @Test
    fun buildsActionWithResolvedContext() {
        val component = A2uiComponent(
            id = "apply_button",
            type = "Button",
            properties = mapOf(
                "child" to JsonPrimitive("apply_label"),
                "action" to Json.parseToJsonElement(
                    """{"event":{"name":"applyClimate","context":{"temperature":{"path":"/climate/temperature"},"seatHeating":{"path":"/climate/seatHeating"}}}}""",
                ),
            ),
        )
        val model = A2uiDataModel(
            Json.parseToJsonElement(
                """{"climate":{"temperature":24,"seatHeating":true}}""",
            ) as JsonObject,
        )

        val action = A2uiActions.fromComponent(
            component = component,
            surfaceId = "climate",
            dataModel = model,
            timestamp = "2026-12-10T00:00:00Z",
        )!!

        assertEquals("applyClimate", action.name)
        assertEquals("apply_button", action.sourceComponentId)
        assertEquals(24.0, action.context["temperature"].asDouble())
        assertEquals(true, action.context["seatHeating"].asBoolean())
        assertTrue(action.toJson().toString().contains("applyClimate"))
    }

    /** functionCall 的 args 同样从数据模型解析,且不会被当成服务端动作。 */
    @Test
    fun buildsLocalFunctionCallWithResolvedArgs() {
        val component = A2uiComponent(
            id = "apply_button",
            type = "Button",
            properties = mapOf(
                "action" to Json.parseToJsonElement(
                    """{"functionCall":{"call":"applyClimate","args":{"temperature":{"path":"/climate/temperature"},"seatHeating":{"path":"/climate/seatHeating"}}}}""",
                ),
            ),
        )
        val model = A2uiDataModel(
            Json.parseToJsonElement(
                """{"climate":{"temperature":26,"seatHeating":true}}""",
            ) as JsonObject,
        )

        val call = A2uiActions.functionCallFrom(component, model)!!

        assertEquals("applyClimate", call.name)
        assertEquals(26.0, call.args["temperature"].asDouble())
        assertEquals(true, call.args["seatHeating"].asBoolean())
        // 本地动作不应同时生成发给 Agent 的 event。
        assertNull(A2uiActions.fromComponent(component, "climate", model))
    }
}
