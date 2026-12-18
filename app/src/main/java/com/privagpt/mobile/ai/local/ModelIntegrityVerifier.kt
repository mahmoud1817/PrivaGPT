package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.core.hardware.HardwareProfile
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream

/** Container metadata inspection, independent from SAF permissions and native runtime state. */
internal object ModelIntegrityVerifier {
    fun inspectLocalFile(file: File, profile: HardwareProfile): LocalModelInfo? = runCatching {
        if (!file.isFile || file.length() < 24L) return null
        file.inputStream().use { inspectModelStream(it, file.name, file.absolutePath, file.length(), profile) }
    }.getOrNull()

    fun inspectModelStream(
        source: InputStream, name: String, path: String, size: Long, profile: HardwareProfile
    ): LocalModelInfo {
        val input = BufferedInputStream(source, 32 * 1024)
        input.mark(8)
        val prefix = ByteArray(8)
        var count = 0
        while (count < prefix.size) {
            val read = input.read(prefix, count, prefix.size - count)
            if (read <= 0) break
            count += read
        }
        input.reset()
        val sizeMb = (size / (1024L * 1024L)).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        if (count == 8 && LiteRtLmContainer.hasMagic(prefix)) {
            val header = LiteRtLmContainer.read(input, size.takeIf { it > 0 })
            return LocalModelInfo(
                name, path, size, sizeMb, isValidGguf = false, architecture = "litert-lm",
                entryTierSafe = size > 0 && sizeMb <= profile.maxLocalModelSizeMb,
                format = LocalModelFormat.LITERT_LM, isValidLiteRtLm = header != null,
                liteRtVersion = header?.version, liteRtTextGeneration = header?.textGeneration == true
            )
        }
        val meta = GgufHeaderParser.parse(input)
        return LocalModelInfo(
            meta.modelName.ifBlank { name }, path, size, sizeMb, meta.valid, meta.architecture,
            meta.version, meta.tensorCount, sizeMb <= profile.maxLocalModelSizeMb,
            format = if (!meta.valid && name.endsWith(".litertlm", true)) LocalModelFormat.LITERT_LM else LocalModelFormat.GGUF
        )
    }
}
