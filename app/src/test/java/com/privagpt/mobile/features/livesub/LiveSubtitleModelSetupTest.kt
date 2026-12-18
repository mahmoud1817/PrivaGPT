package com.privagpt.mobile.features.livesub

import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.features.engine.EngineConfigUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LiveSubtitleModelSetupTest {
    @get:Rule val modelsDir = TemporaryFolder()

    private val qwen = LocalModelInfo("Qwen", "/test/qwen.gguf", 100, 1, true, "qwen2")
    private val encoder = LocalModelInfo("E5", "/test/e5.gguf", 100, 1, true, "bert")

    @Test fun transcribeOnlyNeedsSpeechButNotGguf() {
        val speechFile = modelsDir.newFile("voice.bin")
        val config = EngineConfigUiState(selectedWhisperPath = speechFile.absolutePath)
        assertTrue(liveSubtitleModelSetup(config, emptyList(), SubtitleBackend.LOCAL, false).ready)
        assertFalse(liveSubtitleModelSetup(config, emptyList(), SubtitleBackend.LOCAL, true).ready)
    }

    @Test fun translationAssignmentWinsAndIncompatibleEncoderDoesNotSilentlyFallBack() {
        val speechPath = modelsDir.newFile("voice.bin").absolutePath
        val config = EngineConfigUiState(selectedWhisperPath = speechPath, selectedLocalModelPath = qwen.pathOrUri)
        val bad = config.copy(localRoleModels = mapOf(ModelRole.TRANSLATION to encoder.pathOrUri))
        val fallback = liveSubtitleModelSetup(config, listOf(qwen, encoder), SubtitleBackend.LOCAL, true)
        assertEquals(qwen, fallback.translation)
        assertTrue(fallback.ready)
        assertFalse(liveSubtitleModelSetup(bad, listOf(qwen, encoder), SubtitleBackend.LOCAL, true).ready)
    }

    @Test fun onlineTranslationNeedsAChosenTextModelAndKeyForThisOrigin() {
        val endpoint = "https://example.test/v1"
        val base = EngineConfigUiState(baseUrl = endpoint, apiModel = "",
            configuredOrigins = setOf(EndpointOriginPolicy.normalizeOrigin(endpoint)))
        assertTrue(liveSubtitleModelSetup(base, emptyList(), SubtitleBackend.API, false).ready)
        assertFalse(liveSubtitleModelSetup(base, emptyList(), SubtitleBackend.API, true).ready)
        val assigned = base.copy(cloudRoleModels = mapOf(ModelRole.TRANSLATION to "translation-id"))
        assertTrue(liveSubtitleModelSetup(assigned, emptyList(), SubtitleBackend.API, true).ready)
        assertFalse(liveSubtitleModelSetup(assigned.copy(baseUrl = "https://other.test"), emptyList(), SubtitleBackend.API, true).ready)
    }
}
