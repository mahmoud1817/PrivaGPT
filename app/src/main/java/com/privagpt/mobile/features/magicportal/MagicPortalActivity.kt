package com.privagpt.mobile.features.magicportal

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.photostudio.PhotoStudioActivity
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Foreground, translucent app activity. Android opens it only after the user
 * chooses Smart Portal from the selection toolbar or the text share sheet.
 * It does not watch selections or require the system overlay permission.
 */
class MagicPortalActivity : ComponentActivity() {
    private var received by mutableStateOf(PortalInput())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.setDimAmount(0.22f)
        updateInput(intent)
        setContent {
            PrivaGptTheme {
                Box(
                    modifier = Modifier.fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, indication = null,
                            onClickLabel = null) { finish() }
                        .systemBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Surface(
                        modifier = Modifier.sizeIn(maxWidth = 420.dp).heightIn(max = 520.dp),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 8.dp,
                        shadowElevation = 14.dp
                    ) {
                        if (received.imageShare) {
                            SmartPortalImagePanel(received.image, onClose = { finish() })
                        } else {
                            MagicPortalScreen(
                                initialText = received.text,
                                compact = true,
                                initialMessage = received.message,
                                onBack = { finish() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateInput(intent)
    }

    private fun updateInput(intent: Intent?) {
        val action = intent?.action
        if (intent != null && action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            @Suppress("DEPRECATION")
            val incoming = runCatching {
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }.getOrNull()
            val checked = incoming?.takeIf { uri ->
                uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
                    uri.authority?.startsWith("$packageName.") != true && uri.authority != packageName &&
                    runCatching {
                        checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                            PackageManager.PERMISSION_GRANTED
                    }.getOrDefault(false)
            }
            received = PortalInput(imageShare = true, image = checked)
            return
        }
        val text = runCatching {
            when (action) {
                Intent.ACTION_PROCESS_TEXT -> SmartPortalEntry.selectedText(action,
                    intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT), null, null)
                Intent.ACTION_SEND -> SmartPortalEntry.selectedText(action,
                    null, intent.getCharSequenceExtra(Intent.EXTRA_TEXT), null)
                null -> SmartPortalEntry.selectedText(null, null, null, intent?.getStringExtra(EXTRA_INITIAL_TEXT))
                else -> ""
            }
        }.getOrDefault("")
        received = PortalInput(text, text.isEmpty() && (action == Intent.ACTION_PROCESS_TEXT || action == Intent.ACTION_SEND))
    }

    private data class PortalInput(val text: String = "", val message: Boolean = false,
                                   val imageShare: Boolean = false, val image: Uri? = null)

    companion object {
        const val EXTRA_INITIAL_TEXT = "extra_initial_text"
    }
}


@Composable
private fun SmartPortalImagePanel(uri: Uri?, onClose: () -> Unit) {
    val context = LocalContext.current
    var preview by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loaded by remember(uri) { mutableStateOf(uri == null) }
    var failedOpen by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        if (uri == null) return@LaunchedEffect
        preview = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    require(width > 0 && height > 0 && width.toLong() * height <= 40_000_000L)
                    val scale = minOf(1.0, 480.0 / maxOf(width, height))
                    decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        }
        loaded = true
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(tr("⚡ البوابة الذكية", "⚡ Smart Portal"), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onClose) { Text(tr("إغلاق", "Close")) }
        }
        val bitmap = preview
        if (uri != null && bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = tr("معاينة الصورة المشتركة", "Shared image preview"),
                modifier = Modifier.fillMaxWidth().heightIn(max = 225.dp), contentScale = ContentScale.Fit)
            Text(tr("معاينة محلية. افتح الصورة في الاستوديو لمراجعتها أو قصّها أو إخفاء تفاصيلها.",
                    "Local preview. Open Photo Studio to review, crop or redact the image."),
                style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = {
                failedOpen = runCatching {
                    context.startActivity(Intent(context, PhotoStudioActivity::class.java).apply {
                        action = Intent.ACTION_SEND
                        type = "image/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("Smart Portal image", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    })
                }.isFailure
            }) { Text(tr("فتح في استوديو الصور", "Open in Photo Studio")) }
        } else {
            Text(if (loaded) tr("تعذّر فتح الصورة المشتركة. شارك لقطة شاشة أو صورة واحدة من تطبيق يسمح بقراءتها.",
                    "Couldn't open the shared image. Share one screenshot or photo from an app that grants read access.")
                else tr("جارٍ إعداد المعاينة المحلية…", "Preparing local preview…"))
        }
        if (failedOpen) Text(tr("تعذّر فتح استوديو الصور.", "Couldn't open Photo Studio."),
            color = MaterialTheme.colorScheme.error)
    }
}
