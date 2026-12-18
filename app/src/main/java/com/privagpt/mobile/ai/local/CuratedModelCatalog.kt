package com.privagpt.mobile.ai.local

import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.HardwareProfile
import java.util.Locale

enum class ModelFit(val label: String) {
    FITS("Fits"),
    TIGHT("Tight"),
    WONT_FIT("Won't Fit")
}

data class CuratedModelEntry(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeMb: Int,
    val estimatedRamMb: Int,
    val targetTier: DeviceTier,
    val supportsToolCalling: Boolean = true,
    val supportsVision: Boolean = false,
    val supportsAudio: Boolean = false,
    val bilingualArEn: Boolean = true,
    val sha256: String,
    val sizeBytes: Long,
    val summary: String
)

/**
 * Curated catalog of verified open-weight GGUF models sized across 3 GB, 4-6 GB, and 8-12 GB Android tiers,
 * plus device-fit classification and Hugging Face URL resolution.
 */
object CuratedModelCatalog {

    val MODELS: List<CuratedModelEntry> = listOf(
        CuratedModelEntry(
            id = "qwen2.5-0.5b-q4",
            displayName = "Qwen2.5-0.5B Instruct (Q4_K_M)",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/9217f5db79a29953eb74d5343926648285ec7e67/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sizeMb = 469,
            sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
            sizeBytes = 491400032L,
            estimatedRamMb = 850,
            targetTier = DeviceTier.ENTRY,
            supportsToolCalling = true,
            bilingualArEn = true,
            summary = "Ultra-light 3 GB phone router & offline helper (Arabic + English)."
        ),
        CuratedModelEntry(
            id = "smollm2-360m-q8",
            displayName = "SmolLM2-360M Instruct (Q8_0)",
            fileName = "SmolLM2-360M-Instruct-Q8_0.gguf",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/7be6f65f1db715fe5dc5a4634c0d459b4eed42ec/SmolLM2-360M-Instruct-Q8_0.gguf",
            sizeMb = 369,
            sha256 = "c004ac34cce45e03e4452bca472535bc371fcb0d07ae560bba2c57ce4a284b7b",
            sizeBytes = 386405280L,
            estimatedRamMb = 780,
            targetTier = DeviceTier.ENTRY,
            supportsToolCalling = true,
            bilingualArEn = false,
            summary = "Fastest tiny English model for low-RAM entry phones."
        ),
        CuratedModelEntry(
            id = "qwen2.5-1.5b-q4",
            displayName = "Qwen2.5-1.5B Instruct (Q4_K_M)",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            sizeMb = 1066,
            sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            sizeBytes = 1117320736L,
            estimatedRamMb = 1750,
            targetTier = DeviceTier.MID,
            supportsToolCalling = true,
            bilingualArEn = true,
            summary = "Sweet spot for 4–6 GB phones: strong tool calls & Arabic/English."
        ),
        CuratedModelEntry(
            id = "qwen2.5-3b-q4",
            displayName = "Qwen2.5-3B Instruct (Q4_K_M)",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/7dabda4d13d513e3e842b20f0d435c732f172cbe/qwen2.5-3b-instruct-q4_k_m.gguf",
            sizeMb = 2008,
            sha256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d",
            sizeBytes = 2104932768L,
            estimatedRamMb = 2950,
            targetTier = DeviceTier.MID,
            supportsToolCalling = true,
            bilingualArEn = true,
            summary = "High-accuracy 6–8 GB local assistant with reliable JSON tools."
        ),
        CuratedModelEntry(
            id = "gemma-3-4b-q4",
            displayName = "Gemma 3 4B IT (Q4_K_M)",
            fileName = "gemma-3-4b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/google_gemma-3-4b-it-GGUF/resolve/71506238f970075ca85125cd749c28b1b0eee84e/google_gemma-3-4b-it-Q4_K_M.gguf",
            sizeMb = 2375,
            sha256 = "4996030242583a40aa151ff93f49ed787ac8c25e4120c3ae4588b2e2a7d1ae94",
            sizeBytes = 2489758112L,
            estimatedRamMb = 3500,
            targetTier = DeviceTier.FLAGSHIP,
            supportsToolCalling = true,
            bilingualArEn = true,
            summary = "Strong multilingual reasoning & fast decode on 8–12 GB flagships."
        ),
        CuratedModelEntry(
            id = "qwen2.5-7b-q4",
            // The upstream Q4 release is split; this is the pinned single-file conversion.
            displayName = "Qwen2.5-7B Instruct (Q4_K_M)",
            fileName = "qwen2.5-7b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/8911e8a47f92bac19d6f5c64a2e2095bd2f7d031/Qwen2.5-7B-Instruct-Q4_K_M.gguf",
            sizeMb = 4467,
            sha256 = "65b8fcd92af6b4fefa935c625d1ac27ea29dcb6ee14589c55a8f115ceaaa1423",
            sizeBytes = 4683074240L,
            estimatedRamMb = 6200,
            targetTier = DeviceTier.FLAGSHIP,
            supportsToolCalling = true,
            bilingualArEn = true,
            summary = "Flagship 12 GB+ bilingual agent & RAG reasoning."
        )
    )

    fun estimateRamMb(sizeMb: Int): Int = ((sizeMb * 1.25).toInt() + 350).coerceAtLeast(sizeMb + 250)

    fun evaluateFit(sizeMb: Int, profile: HardwareProfile): ModelFit {
        if (sizeMb > profile.maxLocalModelSizeMb) return ModelFit.WONT_FIT
        val estRam = estimateRamMb(sizeMb)
        // Hard block if estimated RAM exceeds ~78% of total physical RAM
        if (estRam > (profile.totalRamMb * 0.78).toLong()) return ModelFit.WONT_FIT
        // Tight if model is above 85% of currently free RAM or above 75% of tier cap
        if ((profile.availRamMb > 0 && sizeMb > (profile.availRamMb * 0.85).toLong()) ||
            sizeMb > (profile.maxLocalModelSizeMb * 0.78).toInt()
        ) {
            return ModelFit.TIGHT
        }
        return ModelFit.FITS
    }

    /**
     * Resolves either a direct HTTPS `.gguf` URL or Hugging Face repo shorthand:
     * e.g. `Qwen/Qwen2.5-0.5B-Instruct-GGUF/qwen2.5-0.5b-instruct-q4_k_m.gguf`
     *   -> `https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf`
     */
    fun resolveDownloadUrl(rawInput: String): Result<Pair<String, String>> {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a direct .gguf URL or Hugging Face repo/file path."))
        }
        val url = when {
            trimmed.startsWith("https://", ignoreCase = true) -> {
                trimmed.replace("/blob/main/", "/resolve/main/")
            }
            trimmed.startsWith("hf://", ignoreCase = true) -> {
                val rel = trimmed.substringAfter("://").trimStart('/')
                buildHfResolveUrl(rel) ?: return Result.failure(
                    IllegalArgumentException("Expected hf://owner/repo/model.gguf")
                )
            }
            trimmed.count { it == '/' } >= 2 && !trimmed.contains(' ') -> {
                buildHfResolveUrl(trimmed) ?: return Result.failure(
                    IllegalArgumentException("Expected owner/repo/filename.gguf")
                )
            }
            else -> return Result.failure(
                IllegalArgumentException("Enter an https:// URL or Hugging Face path like owner/repo/file.gguf")
            )
        }
        val cleanPath = url.substringBefore('?').substringBefore('#')
        val fileName = cleanPath.substringAfterLast('/').ifBlank { "downloaded_model.gguf" }
            .let { if (it.lowercase(Locale.ROOT).endsWith(".gguf")) it else "$it.gguf" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return Result.success(url to fileName)
    }

    private fun buildHfResolveUrl(path: String): String? {
        val parts = path.split('/').filter { it.isNotBlank() }
        if (parts.size < 3) return null
        val owner = parts[0]
        val repo = parts[1]
        val filePath = parts.drop(2).joinToString("/")
        return "https://huggingface.co/$owner/$repo/resolve/main/$filePath"
    }
}
