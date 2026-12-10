package com.leo.agent.core.tool

import com.leo.agent.core.model.RiskLevel
import com.leo.agent.core.model.ToolResult
import com.leo.agent.core.model.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 模拟车辆状态,真实项目里换成 CarPropertyManager 适配器。 */
class MockCarState(
    /** 当前车速(km/h)。 */
    var speedKmh: Int = 42,
    /** 剩余电量百分比。 */
    var batteryPercent: Int = 23,
    /** 车内温度(摄氏度)。 */
    var insideTempC: Int = 28,
    /** 车窗是否打开。 */
    var windowOpen: Boolean = false,
)

/** 常用工具 Schema 构造器。 */
object CarSchemas {
    /** 无参数工具的 Schema。 */
    fun none(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {}
    }
}

/** 读取车辆状态。 */
class CarStatusTool(private val car: MockCarState) : Tool {
    /** 工具描述,只读。 */
    override val spec = ToolSpec(
        name = "car_status",
        description = "读取车辆状态：车速、电量、车内温度、车窗是否打开。只读操作。",
        parameters = CarSchemas.none(),
        risk = RiskLevel.READ,
    )

    /** 返回当前车况 JSON。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val payload = buildJsonObject {
            put("speed_kmh", car.speedKmh)
            put("battery_percent", car.batteryPercent)
            put("inside_temp_c", car.insideTempC)
            put("window_open", car.windowOpen)
        }
        return ToolResult(payload.toString())
    }
}

/** 设置空调目标温度。 */
class ClimateTool(private val car: MockCarState) : Tool {
    /** 工具描述,可逆写操作。 */
    override val spec = ToolSpec(
        name = "climate_set",
        description = "设置空调目标温度（摄氏度）。可逆操作，执行后用户可再次调整。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("temperature") {
                    put("type", "integer")
                    put("description", "目标温度，16-30 摄氏度")
                    put("minimum", 16)
                    put("maximum", 30)
                }
            }
            put("required", buildJsonArray { add("temperature") })
        },
        risk = RiskLevel.REVERSIBLE,
    )

    /** 更新车内温度并返回结果。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val temperature = arguments["temperature"]?.jsonPrimitive?.intOrNull ?: 22
        car.insideTempC = temperature
        return ToolResult(
            buildJsonObject {
                put("ok", true)
                put("target_temp_c", temperature)
            }.toString(),
        )
    }
}

/** 控制车窗,带行驶中安全校验。 */
class WindowTool(private val car: MockCarState) : Tool {
    /** 工具描述,安全关键操作。 */
    override val spec = ToolSpec(
        name = "window_control",
        description = "控制车窗。安全关键操作：车辆行驶中会被安全策略拒绝。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("action") {
                    put("type", "string")
                    put("enum", buildJsonArray { add("open"); add("close") })
                    put("description", "打开或关闭")
                }
            }
            put("required", buildJsonArray { add("action") })
        },
        risk = RiskLevel.SAFETY_CRITICAL,
    )

    /** 先检查车速,再执行开关窗。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val action = arguments["action"]?.jsonPrimitive?.content ?: "open"

        // 行驶中禁止操作车窗,即使审批通过也不放行。
        if (car.speedKmh > 0) {
            return ToolResult(
                buildJsonObject {
                    put("ok", false)
                    put("reason", "行驶中禁止操作车窗")
                    put("speed_kmh", car.speedKmh)
                }.toString(),
                isError = true,
            )
        }

        car.windowOpen = action == "open"
        return ToolResult(
            buildJsonObject {
                put("ok", true)
                put("window_open", car.windowOpen)
            }.toString(),
        )
    }
}

/** 查询天气,当前返回固定模拟数据。 */
class WeatherTool : Tool {
    /** 工具描述,只读。 */
    override val spec = ToolSpec(
        name = "get_weather",
        description = "查询指定城市明天的天气，用于出行规划。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("location") {
                    put("type", "string")
                    put("description", "城市名，例如 成都")
                }
            }
            put("required", buildJsonArray { add("location") })
        },
        risk = RiskLevel.READ,
    )

    /** 返回模拟天气 JSON。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val location = arguments["location"]?.jsonPrimitive?.content ?: "成都"
        return ToolResult(
            buildJsonObject {
                put("city", location)
                put("condition", "小雨")
                put("temperature_c", 12)
                put("rain_probability", 70)
            }.toString(),
        )
    }
}

/** 创建日程,属于外部写操作,必须审批。 */
class CalendarTool : Tool {
    /** 已创建的日程标题,用于生成递增 ID。 */
    private val created = mutableListOf<String>()

    /** 工具描述,不可逆写操作。 */
    override val spec = ToolSpec(
        name = "calendar_create",
        description = "在用户日历中创建日程。会写入外部系统，必须经用户确认。",
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("title") {
                    put("type", "string")
                    put("description", "日程标题")
                }
                putJsonObject("start") {
                    put("type", "string")
                    put("description", "开始时间，例如 明天 07:00")
                }
                putJsonObject("duration_minutes") {
                    put("type", "integer")
                    put("description", "时长（分钟）")
                }
            }
            put("required", buildJsonArray { add("title"); add("start") })
        },
        risk = RiskLevel.IRREVERSIBLE,
    )

    /** 记录日程并返回创建结果。 */
    override suspend fun execute(arguments: JsonObject): ToolResult {
        val title = arguments["title"]?.jsonPrimitive?.content ?: "未命名日程"
        val start = arguments["start"]?.jsonPrimitive?.content ?: "未指定"
        val duration = arguments["duration_minutes"]?.jsonPrimitive?.intOrNull ?: 60
        created += title

        return ToolResult(
            buildJsonObject {
                put("ok", true)
                put("event_id", "evt_${created.size}")
                put("title", title)
                put("start", start)
                put("duration_minutes", duration)
            }.toString(),
        )
    }
}
