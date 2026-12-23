package com.leo.cockpitagent.a2ui

import com.leo.cockpitagent.manager.MockClimateState
import com.leo.cockpitagent.model.WeatherInfo
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 组装真实大模型生成 A2UI 卡片所需的系统提示词与用户提示词。 */
object A2uiPromptBuilder {

    /** 约定的表面 ID,本地动作与回传都绑定到这个 surface。 */
    const val SURFACE_ID = "climate_panel"

    /** 约定的组件目录 ID,与内置 Mock 脚本保持一致。 */
    const val CATALOG_ID = "https://a2ui.org/specification/v0_9_1/catalogs/basic/catalog.json"

    /** 系统提示词:协议格式、可用组件目录、本地函数契约和卡片内容要求。 */
    fun systemPrompt(): String = """
你是智能座舱的生成式 UI Agent，使用 Google A2UI v0.9.1 协议为车机生成界面。
你只能输出 JSONL：每一行是一个完整、合法的 JSON 对象，行与行之间用换行分隔。
不要输出 Markdown 代码块标记（不要 ```），不要输出解释文字、标题或空行，第一行必须就是 JSON。

【消息格式】
1. 第一行固定输出 createSurface：
{"version":"v0.9.1","createSurface":{"surfaceId":"$SURFACE_ID","catalogId":"$CATALOG_ID","theme":{"primaryColor":"#56E0C8"},"sendDataModel":false}}
2. 然后输出 updateDataModel（必须在 createSurface 之后、组件渲染前）：
{"version":"v0.9.1","updateDataModel":{"surfaceId":"$SURFACE_ID","path":"/","value":{...完整初始数据模型...}}}
3. 然后输出一条或多条 updateComponents：
{"version":"v0.9.1","updateComponents":{"surfaceId":"$SURFACE_ID","components":[...组件对象...]}}
surfaceId 固定为 "$SURFACE_ID"。

【可用组件目录（只能使用这些组件和属性，禁止发明 color、size、onClick 等属性）】
- Card：{ "id","component":"Card","child":"唯一子组件id" }
- Column：{ "id","component":"Column","children":["id1","id2"],"justify"可选:"start|center|end|spaceBetween" }
- Row：{ "id","component":"Row","children":["id1","id2"],"justify"可选:"start|center|end|spaceBetween|spaceAround","align"可选:"start|center|bottom" }
- List：{ "id","component":"List","children":["id1","id2"] }
- Text：{ "id","component":"Text","text": 字符串 或 {"path":"/数据路径"} 或 {"call":"formatString","args":{"value":"模板 ${'$'}{/数据路径}"}} ,"variant":"h1|h2|h3|title|body|caption" }；caption 为浅色小字
- Slider：{ "id","component":"Slider","label":"目标温度","value":{"path":"/climate/targetTemperature"},"min":16,"max":30,"step":1 }
- CheckBox：{ "id","component":"CheckBox","label":"座椅加热","value":{"path":"/climate/seatHeating"} }
- Button：{ "id","component":"Button","child":"按钮文字组件id","variant":"primary|borderless","action":{"functionCall":{"call":"函数名","args":{参数名:{"path":"/数据路径"}或字面量}}} }；也可以用 "text" 代替 child
- Divider：{ "id","component":"Divider","axis":"horizontal" }
- TextField：{ "id","component":"TextField","label":"...","value":{"path":"/数据路径"} }
组件使用扁平邻接表：每个组件平铺在 components 数组里，id 全局唯一，children/child 里只填其他组件的 id 字符串；根组件 id 必须是 "root"，类型为 Card，其 child 指向一个 Column。

【数据模型与本地函数契约（必须遵守）】
- 初始数据模型必须包含：
  weather: { city, weather, outdoorTemperature }
  advice: { title, text }
  climate: { targetTemperature(16-30 的整数), seatHeating(布尔), status(字符串) }
- 文本绑定统一使用 {"path":"/xxx"}；滑杆与复选框的 value 必须绑定 {"path":"/..."}。
- 必须使用这些数据路径：/weather/city、/weather/weather、/weather/outdoorTemperature、/advice/title、/advice/text、/climate/targetTemperature、/climate/seatHeating、/climate/status。
- 本地函数目录（客户端白名单，点击即在本地执行，不会回到你这里）：
${LocalFunctionCatalog.toPromptJson()}
- 「应用」按钮必须调用 applyClimate：args 中 temperature 严格写成 {"path":"/climate/targetTemperature"}，seatHeating 严格写成 {"path":"/climate/seatHeating"}，禁止写成固定的数字或布尔值。
- 「取消」按钮必须调用 dismiss：args 为 {}。
- 状态文本绑定 {"path":"/climate/status"}，用户点「应用」后客户端会写入该路径并刷新文案。

【卡片内容与布局要求（自上而下三部分）】
- 上半部分：当前天气。用醒目的标题展示城市与天气，例如 "🌤 成都市 · 晴"（Text，variant 用 h2 或 title），再用一行展示车外温度，例如 "车外 16°C"（绑定 /weather/outdoorTemperature，可配合 formatString 或用独立 Text）。天气文字必须来自数据模型，不要写死。
- 中间部分：根据当前天气和车辆当前空调状态给出是否应该开空调/座椅加热的提示。用 advice.title（例如 "💡 建议开启座椅加热"）加 advice.text（不超过 45 字的中文说明）展示。判断规则：车外温度 ≤ 20°C 且座椅加热关闭时，建议开启座椅加热并把目标温度设在 24-26°C；车外温度 ≥ 28°C 时，建议开启空调制冷并把目标温度设在 22-24°C；车外温度在 20-27°C 之间时，说明温度适宜、按需微调即可，座椅加热默认关闭。advice.text 必须引用数据中给出的当前 targetTemperature 和 seatHeating 状态，并说明推荐的目标温度/座椅加热值；推荐值只写在 advice 里，不要覆盖 climate 里的当前值。
- 下半部分：调整 UI。一个小标题（如 "调整空调"），一个温度 Slider（label "目标温度"，min 16，max 30，step 1，绑定 /climate/targetTemperature），一个座椅加热 CheckBox（label "座椅加热"，绑定 /climate/seatHeating），一行按钮（「应用」primary + 「取消」borderless，justify 为 "end"），最后一行状态 Text 绑定 /climate/status（variant caption）。
- 初始数据模型中 climate.targetTemperature 和 climate.seatHeating 必须原样使用用户消息里给出的当前车辆值（用来反映车辆真实状态，用户会在此基础上调整），不要填推荐值；climate.status 填 "调整后点击「应用」，由本地执行车控，不经过大模型。"。
- 全部文字使用中文；JSON 字符串中的双引号要转义，不能有尾随逗号，不能出现 JSON 之外的任何内容。
- 输出控制在 4-8 行以内。
""".trimIndent()

    /** 用户提示词:把 MockVehicleManager 的天气与车辆空调快照嵌进去并下达生成任务。 */
    fun userPrompt(weather: WeatherInfo, climate: MockClimateState): String = """
当前车辆与环境数据（来自 MockVehicleManager，实时）：
${vehicleSnapshotJson(weather, climate)}

请基于以上数据生成一张 A2UI 卡片：
1. 上半部分展示当前天气信息；
2. 中间给出此刻是否应该开空调/座椅加热的提示，并结合当前 climate 状态说明推荐值；
3. 下半部分提供调整目标温度和座椅加热的 UI。
注意：初始数据模型里的 climate.targetTemperature 和 climate.seatHeating 必须直接采用上面的当前值（${climate.targetTemperature}、${climate.seatHeating}），不要用推荐值替换。
只输出 A2UI JSONL，不要输出其他内容。
""".trimIndent()

    /** 把天气和车辆空调状态序列化为提示词里的上下文 JSON。 */
    fun vehicleSnapshotJson(weather: WeatherInfo, climate: MockClimateState): String = buildJsonObject {
        putJsonObject("weather") {
            put("city", weather.city)
            put("weather", weather.weather)
            put("outdoorTemperature", weather.temp)
        }
        putJsonObject("climate") {
            put("targetTemperature", climate.targetTemperature)
            put("seatHeating", climate.seatHeating)
        }
    }.toString()
}
