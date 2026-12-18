package com.privagpt.mobile.features.livesub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Clean single-session MediaProjection consent helper for Android 14/15/16+ compliance.
 * Always requests explicit Android system consent.
 */
class MediaProjectionConsentActivity : ComponentActivity() {

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            LiveSubtitleService.startWithProjection(this, result.resultCode, data, intent.subtitleOptions())
        } else {
            Toast.makeText(this, "Media capture permission declined.", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    companion object {
        fun launch(context: Context) = launch(context, MediaSubtitleOptions())

        internal fun launch(context: Context, options: MediaSubtitleOptions) {
            context.startActivity(
                Intent(context, MediaProjectionConsentActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putSubtitleOptions(options)
                }
            )
        }
    }
}


internal fun Intent.putSubtitleOptions(options: MediaSubtitleOptions) {
    putExtra("subtitle_backend", options.backend.name)
    putExtra("subtitle_source_code", options.sourceCode)
    putExtra("subtitle_target", options.targetLanguage)
}

internal fun Intent.subtitleOptions(): MediaSubtitleOptions = MediaSubtitleOptions(
    backend = if (getStringExtra("subtitle_backend") == SubtitleBackend.API.name) SubtitleBackend.API
        else SubtitleBackend.LOCAL,
    sourceCode = getStringExtra("subtitle_source_code")?.takeIf { it in setOf("en", "ja", "ar") },
    targetLanguage = getStringExtra("subtitle_target")
)
