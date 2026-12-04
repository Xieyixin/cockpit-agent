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

class AgentLoopTest {

    private fun runtime(gate: ApprovalGate): AgentRuntime = DemoAgent.create(
        approvalGate = gate,
        llm = MockLlmClient(stepDelayMs = 0, tokenDelayMs = 0),
    )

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
