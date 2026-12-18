package com.privagpt.mobile.features.voicememo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.privagpt.mobile.AppContainer
import com.privagpt.mobile.features.livesub.MediaSubtitleOptions
import com.privagpt.mobile.features.livesub.SubtitleBackend
import com.privagpt.mobile.features.livesub.SubtitleFileEngine
import com.privagpt.mobile.features.livesub.SubtitleInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ImportedVoiceMemo(
    val sourceName: String,
    val durationSec: Int,
    val transcript: String,
    val unrecognizedSegments: Int
)

internal object VoiceMemoImport {
    // Some recorders expose AMR/3GP, Ogg or Opus as generic documents rather than audio/*.
    val pickerTypes = arrayOf("audio/*", "application/ogg", "application/octet-stream", "video/3gpp", "video/mp4")

    suspend fun fromFile(
        context: Context,
        container: AppContainer,
        uri: Uri,
        languageCode: String?,
        progress: suspend (String) -> Unit
    ): ImportedVoiceMemo {
        SubtitleInference.readiness(container, SubtitleBackend.LOCAL)?.let { throw MissingWhisper() }
        val fileName = withContext(Dispatchers.IO) {
            val rawName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { row -> if (row.moveToFirst()) row.getString(0) else null }
            }.getOrNull()
            VoiceMemoEngine.cleanSourceName(rawName)
        }
        val result = SubtitleFileEngine.generate(
            context, container, uri, MediaSubtitleOptions(SubtitleBackend.LOCAL, languageCode),
            segmentSeconds = 20, progress = progress
        )
        return ImportedVoiceMemo(
            sourceName = fileName,
            durationSec = ((result.mediaDurationUs + 999_999L) / 1_000_000L).toInt().coerceAtLeast(1),
            transcript = result.cues.joinToString("\n") { it.original },
            unrecognizedSegments = result.unrecognizedChunks
        )
    }

    class MissingWhisper : IllegalStateException("اختر ملف نموذج Whisper محليًا من إعدادات المحرك أولًا.")
}
