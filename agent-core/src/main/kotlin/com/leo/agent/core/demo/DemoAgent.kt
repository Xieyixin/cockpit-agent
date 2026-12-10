package com.leo.agent.core.demo

import com.leo.agent.core.loop.AgentLoop
import com.leo.agent.core.loop.ApprovalGate
import com.leo.agent.core.loop.AutoApproveGate
import com.leo.agent.core.mock.MockLlmClient
import com.leo.agent.core.model.LlmClient
import com.leo.agent.core.tool.CalendarTool
import com.leo.agent.core.tool.CarStatusTool
import com.leo.agent.core.tool.ClimateTool
import com.leo.agent.core.tool.MockCarState
import com.leo.agent.core.tool.ToolRegistry
import com.leo.agent.core.tool.WeatherTool
import com.leo.agent.core.tool.WindowTool

/** 演示用系统提示词。 */
object Prompts {
    /** 座舱助手的角色、工作方式和安全规则。 */
    val COCKPIT = """
        你是「CoPilot」，一个运行在手机上的座舱出行助手原型。

        工作方式：
        1. 先调用工具读取事实（车况、天气、日程），不要凭空假设。
        2. 需要改变车辆或外部系统时，调用对应工具；高风险操作会由系统向用户请求确认。
        3. 工具返回错误时，向用户解释原因并给出替代方案，不要假装成功。
        4. 回答简洁，用中文，最多 5 句话。

        安全规则：车辆行驶中，禁止执行影响驾驶安全的操作。
    """.trimIndent()
}

/** 组装好的一套 Agent 运行时,便于 App 和测试复用。 */
data class AgentRuntime(
    /** Agent 循环。 */
    val loop: AgentLoop,
    /** 模拟车辆状态。 */
    val car: MockCarState,
    /** 已注册的工具。 */
    val registry: ToolRegistry,
)

/** 演示用 Agent 工厂。 */
object DemoAgent {

    /** 创建默认的座舱 Agent:5 个 mock 工具 + 可注入的模型和审批。 */
    fun create(
        approvalGate: ApprovalGate = AutoApproveGate,
        llm: LlmClient = MockLlmClient(),
    ): AgentRuntime {
        val car = MockCarState()
        val registry = ToolRegistry().registerAll(
            CarStatusTool(car),
            ClimateTool(car),
            WindowTool(car),
            WeatherTool(),
            CalendarTool(),
        )

        return AgentRuntime(
            loop = AgentLoop(
                llm = llm,
                tools = registry,
                approvalGate = approvalGate,
            ),
            car = car,
            registry = registry,
        )
    }
}
