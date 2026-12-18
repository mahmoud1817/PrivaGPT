package com.privagpt.mobile.ai.common

import com.privagpt.mobile.core.hardware.PreferredAiMode

/** A role selects a runtime-compatible model, not a claim about the model's quality or expertise. */
enum class ModelRole(val preferenceId: String, val localGgufSupported: Boolean) {
    TRANSLATION("translation", true),
    FILES_QA("files_qa", true),
    TOOL_PLANNING("tool_planning", true),
    VISION("vision", false);

    fun resolveMode(requested: PreferredAiMode, hasLocalAssignment: Boolean): PreferredAiMode =
        if (requested == PreferredAiMode.HYBRID_LOCAL_CLOUD &&
            localGgufSupported && (hasLocalAssignment || this == TRANSLATION)
        ) PreferredAiMode.LOCAL_GGUF else requested

    fun acceptsLocalModel(model: LocalModelInfo): Boolean =
        localGgufSupported && isLikelyGenerative(model)
}

internal enum class GenerationBlock(val ar: String, val en: String) {
    EMBEDDING_ONLY("نموذج للبحث وقياس تشابه النصوص فقط؛ لا يُستخدم للمحادثة.", "This is a search embedding model, not a chat model."),
    OTHER_TASK("هذا النموذج مخصص لمهمة أخرى ولا يولّد ردودًا للمحادثة.", "This model is for another task and cannot generate chat replies."),
    INVALID("ملف النموذج غير صالح أو نوعه غير معروف.", "The local model file is invalid or its format could not be verified.")
}

private val embeddingName = Regex("""(?:^|[^a-z0-9])(embeddings?|rerank(?:er)?|e5|bge|nomic)(?:$|[^a-z0-9])""")
private val nonTextName = Regex("""(?:^|[^a-z0-9])(mmproj|whisper)(?:$|[^a-z0-9])""")

internal fun generationBlock(model: LocalModelInfo): GenerationBlock? {
    if (!model.isValidLocalModel) return GenerationBlock.INVALID
    if (model.format == LocalModelFormat.LITERT_LM) {
        return if (model.liteRtTextGeneration) null else GenerationBlock.OTHER_TASK
    }
    val name = model.displayName.lowercase()
    val arch = model.architecture.lowercase().trim()
    // Metadata still identifies encoders when the SAF display name is an opaque document ID.
    if (arch.contains("bert") || arch in setOf("jina-embeddings-v3", "modern-bert") || embeddingName.containsMatchIn(name)) {
        return GenerationBlock.EMBEDDING_ONLY
    }
    if (arch in setOf("clip", "whisper") || nonTextName.containsMatchIn(name)) return GenerationBlock.OTHER_TASK
    if (arch.isEmpty() || arch == "unknown") return GenerationBlock.INVALID
    return null
}

internal fun isLikelyGenerative(model: LocalModelInfo): Boolean = generationBlock(model) == null
