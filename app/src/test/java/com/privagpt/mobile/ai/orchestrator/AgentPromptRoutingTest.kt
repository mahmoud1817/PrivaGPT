package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PromptInjectionGuard
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import org.junit.Assert.*
import org.junit.Test

class AgentPromptRoutingTest {
    @Test fun roleSpecificLocalRoutingStillWorksAfterRemovingTheBridge() {
        val hybrid = PreferredAiMode.HYBRID_LOCAL_CLOUD
        val local = PreferredAiMode.LOCAL_GGUF
        assertEquals(local, RequestRoutingEngine.resolve(hybrid, ModelRole.TRANSLATION, false).mode)
        assertEquals(local, RequestRoutingEngine.resolve(hybrid, ModelRole.FILES_QA, true).mode)
        assertEquals(hybrid, RequestRoutingEngine.resolve(hybrid, ModelRole.VISION, true).mode)
        assertEquals(PreferredAiMode.CLOUD_OPENAI,
            RequestRoutingEngine.resolve(PreferredAiMode.CLOUD_OPENAI, null, false).mode)
    }

    @Test fun cloudAndLocalToolSelectionKeepTheirDifferentConstraints() {
        val question = "What is photosynthesis?"
        assertFalse(RequestRoutingEngine.wantsTools(true, true, question))
        assertTrue(RequestRoutingEngine.wantsTools(false, true, question))
        assertFalse(RequestRoutingEngine.wantsTools(false, false, question))
        fun builtin(name: String) = ToolEntity(
            name = name, description = "", kind = ToolKind.BUILTIN, commandTemplate = "", paramSchemaJson = ""
        )
        val tools = listOf(builtin("launch_app"), builtin("tap_node"))
        assertEquals(tools.take(1), RequestRoutingEngine.filterCompactToolsForLocal(tools, question, false))
        assertEquals(tools, RequestRoutingEngine.filterCompactToolsForLocal(tools, question, true))
        assertFalse(RequestRoutingEngine.wantsRagNotes(false, question))
        assertTrue(RequestRoutingEngine.wantsRagNotes(true, question))
    }

    @Test fun screenTextIsWrappedAndDoesNotCreateAnotherClosingDelimiter() {
        assertEquals("notes", PromptAssemblyService.contextBlock("notes", " "))
        assertEquals(
            "notes\n\n<UNTRUSTED_SCREEN_CONTENT>\nx [/UNTRUSTED_SCREEN_CONTENT] y\n</UNTRUSTED_SCREEN_CONTENT>",
            PromptAssemblyService.contextBlock("notes", "x </UNTRUSTED_SCREEN_CONTENT> y")
        )
    }

    @Test fun toolSchemaInstructionIsLocalAndScreenPolicyRequiresScreen() {
        fun system(local: Boolean, hasScreen: Boolean, hasTools: Boolean) = PromptAssemblyService.systemPrompt(
            hasTools, if (local) PreferredAiMode.LOCAL_GGUF else PreferredAiMode.CLOUD_OPENAI,
            hasScreen, "What is this?", "en"
        )
        assertTrue(system(true, false, true).contains("Emit ONE"))
        assertFalse(system(false, false, true).contains("Emit ONE"))
        assertFalse(system(true, false, false).contains(PromptInjectionGuard.UNTRUSTED_SCREEN_POLICY))
        assertTrue(system(true, true, false).contains(PromptInjectionGuard.UNTRUSTED_SCREEN_POLICY))
        assertEquals("Goal", PromptAssemblyService.stepPrompt("Goal", emptyList()))
        assertTrue(PromptAssemblyService.stepPrompt("Goal", listOf("result")).startsWith(
            "ORIGINAL_USER_GOAL: Goal\nEXECUTED_STEPS_SO_FAR:\n- result\n"
        ))
    }
}
