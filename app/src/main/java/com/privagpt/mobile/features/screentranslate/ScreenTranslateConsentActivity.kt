package com.privagpt.mobile.features.screentranslate

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Single-session MediaProjection consent helper for zero-Accessibility Screen Translate
 * (Android 14/15/16+ compliant).
 */
class ScreenTranslateConsentActivity : ComponentActivity() {

    private var captureId: Long = ScreenTranslateOverlayService.NO_CAPTURE_ID

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null && captureId > 0L) {
            ScreenTranslateOverlayService.startWithProjection(this, result.resultCode, data, captureId)
        } else {
            ScreenTranslateOverlayService.notifyConsentDeclined(this, captureId)
            Toast.makeText(this, "Screen capture consent declined.", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureId = intent.getLongExtra(EXTRA_CAPTURE_ID, ScreenTranslateOverlayService.NO_CAPTURE_ID)
        if (savedInstanceState != null) return
        if (captureId <= 0L) {
            ScreenTranslateOverlayService.notifyConsentDeclined(this, captureId)
            finish()
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val consentIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else mpm.createScreenCaptureIntent()
        runCatching {
            projectionLauncher.launch(consentIntent)
        }.onFailure {
            ScreenTranslateOverlayService.notifyConsentDeclined(this, captureId)
            finish()
        }
    }

    companion object {
        const val EXTRA_CAPTURE_ID = "capture_id"

        fun launch(context: Context, captureId: Long) {
            context.startActivity(
                Intent(context, ScreenTranslateConsentActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(EXTRA_CAPTURE_ID, captureId)
                }
            )
        }
    }
}
