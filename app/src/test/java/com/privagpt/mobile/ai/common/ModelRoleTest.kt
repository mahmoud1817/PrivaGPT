package com.privagpt.mobile.ai.common

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRoleTest {
    private val text = LocalModelInfo("Qwen3-0.6B-Q8_0.gguf", "/models/qwen.gguf", 400_000_000, 381, true, "qwen3")

    @Test
    fun `assignments only allow compatible local text roles`() {
        assertTrue(ModelRole.TRANSLATION.acceptsLocalModel(text))
        assertTrue(ModelRole.FILES_QA.acceptsLocalModel(text))
        assertTrue(ModelRole.TOOL_PLANNING.acceptsLocalModel(text))
        assertFalse(ModelRole.VISION.acceptsLocalModel(text))
        assertFalse(ModelRole.FILES_QA.acceptsLocalModel(text.copy(displayName = "multilingual-e5-small-q8.gguf")))
        assertFalse(ModelRole.TRANSLATION.acceptsLocalModel(text.copy(architecture = "bert")))
        assertFalse(ModelRole.TOOL_PLANNING.acceptsLocalModel(text.copy(displayName = "mmproj-qwen3.gguf")))
        assertFalse(ModelRole.FILES_QA.acceptsLocalModel(text.copy(isValidGguf = false)))
    }

    @Test
    fun `bert encoder with opaque SAF name is blocked from every generation role`() {
        val encoder = text.copy(
            displayName = "msf%3A3271",
            pathOrUri = "content://downloads/document/msf%3A3271",
            sizeBytes = 128_000_000,
            sizeMb = 125,
            architecture = " BERT "
        )
        assertEquals(GenerationBlock.EMBEDDING_ONLY, generationBlock(encoder))
        assertTrue(ModelRole.entries.none { it.acceptsLocalModel(encoder) })
        assertEquals(GenerationBlock.EMBEDDING_ONLY, generationBlock(encoder.copy(architecture = "xlm-roberta-bert")))
        assertEquals(GenerationBlock.INVALID, generationBlock(encoder.copy(architecture = "unknown")))
        assertEquals(null, generationBlock(text))
    }

    @Test
    fun `hybrid does not silently fall back to cloud for a local assignment`() {
        assertEquals(PreferredAiMode.LOCAL_GGUF, ModelRole.TOOL_PLANNING.resolveMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, true))
        assertEquals(PreferredAiMode.HYBRID_LOCAL_CLOUD, ModelRole.TOOL_PLANNING.resolveMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, false))
        assertEquals(PreferredAiMode.LOCAL_GGUF, ModelRole.TRANSLATION.resolveMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, false))
        assertEquals(PreferredAiMode.LOCAL_GGUF, ModelRole.TRANSLATION.resolveMode(PreferredAiMode.LOCAL_GGUF, true))
        assertEquals(PreferredAiMode.CLOUD_OPENAI, ModelRole.TRANSLATION.resolveMode(PreferredAiMode.CLOUD_OPENAI, true))
        assertEquals(PreferredAiMode.HYBRID_LOCAL_CLOUD, ModelRole.VISION.resolveMode(PreferredAiMode.HYBRID_LOCAL_CLOUD, false))
    }

    @Test
    fun `Each role has a stable unique persistence identifier`() {
        assertEquals(setOf("translation", "files_qa", "tool_planning", "vision"), ModelRole.entries.map { it.preferenceId }.toSet())
    }
}
