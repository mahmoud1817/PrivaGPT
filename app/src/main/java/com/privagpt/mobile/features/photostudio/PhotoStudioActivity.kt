package com.privagpt.mobile.features.photostudio

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.privagpt.mobile.ui.theme.PrivaGptTheme

/**
 * Direct system Share-Sheet target for image MIME intents, opening [PhotoStudioScreen]
 * directly on top of shared screenshots or Gallery photos.
 */
class PhotoStudioActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val sharedUri = runCatching {
            if (intent?.action != Intent.ACTION_SEND || intent?.type?.startsWith("image/") != true) {
                return@runCatching null
            }
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
            uri?.takeIf {
                it.scheme == "content" && !it.authority.isNullOrBlank() &&
                    checkUriPermission(it, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }.getOrNull()

        setContent {
            PrivaGptTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        PhotoStudioScreen(
                            onBack = { finish() },
                            initialImageUri = sharedUri
                        )
                    }
                }
            }
        }
    }
}
