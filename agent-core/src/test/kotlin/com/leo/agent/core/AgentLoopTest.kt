package com.leo.agent.core

import com.leo.agent.core.demo.AgentRuntime
import com.leo.agent.core.demo.DemoAgent
import com.leo.agent.core.demo.Prompts
import com.leo.agent.core.loop.AgentEvent
import com.leo.agent.core.loop.AgentSession
import com.leo.agent.core.loop.ApprovalGate
import com.leo.agent.core.mock.MockLlmClient
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

/** AgentLoop 的核心行为测试。 */
class AgentLoopTest {

    /** 构造无延迟的测试运行时,避免等待流式动画。 */
    private fun runtime(gate: ApprovalGate): AgentRuntime = DemoAgent.create(
        approvalGate = gate,
        llm = MockLlmClient(stepDelayMs = 0, tokenDelayMs = 0),
    )

    /** 出行规划应依次调用车况、天气、日历并正常结束。 */
    @Test
    fun `trip flow runs through tools and completes`() = runBlocking {
        val events = mutableListOf<AgentEvent>()
        runtime { true }
            .loop
            .run(AgentSession(Prompts.COCKPIT), "明早送孩子上学，然后去机场")
            .collect { events += it }

        assertTrue(events.any { it is AgentEvent.ToolFinished && it.call.name == "car_status" })
        assertTrue(events.any { it is AgentEvent.ToolFinished && it.call.name == "get_weather" })
        assertTrue(events.any { it is AgentEvent.ApprovalRequested })
        assertTrue(events.last() is AgentEvent.Completed)
    }

    /** 用户拒绝写操作后,工具结果应标记失败,循环仍能收尾。 */
    @Test
    fun `denied tool is reported and loop still completes`() = runBlocking {
        val events = mutableListOf<AgentEvent>()
        val denyWrites: ApprovalGate = ApprovalGate { request ->
            request.spec.name != "calendar_create"
        }

        runtime(denyWrites)
            .loop
            .run(AgentSession(Prompts.COCKPIT), "明早送孩子上学，然后去机场")
            .collect { events += it }

        assertTrue(events.any { it is AgentEvent.ApprovalResolved && !it.approved })
        assertTrue(
            events.any {
                it is AgentEvent.ToolFinished &&
                    it.call.name == "calendar_create" &&
                    it.result.isError
            },
        )
        assertTrue(events.last() is AgentEvent.Completed)
    }

    /** 行驶中开窗即使审批通过,也应被工具层安全策略拦截。 */
    @Test
    fun `safety critical tool is blocked while driving`() = runBlocking {
        val events = mutableListOf<AgentEvent>()
        runtime { true }
            .loop
            .run(AgentSession(Prompts.COCKPIT), "把车窗打开透透气")
            .collect { events += it }

        assertTrue(events.any { it is AgentEvent.ApprovalRequested && it.spec.name == "window_control" })
        assertTrue(
            events.any {
                it is AgentEvent.ToolFinished &&
                    it.call.name == "window_control" &&
                    it.result.isError
            },
        )
        assertTrue(events.last() is AgentEvent.Completed)
    }
}
