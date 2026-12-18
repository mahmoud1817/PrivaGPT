package com.privagpt.mobile.features.zipkit

import android.content.Intent
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ZipArchiverScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember {
        val sample = ZipArchiverEngine.createZip(
            listOf(
                "readme.txt" to "PrivaGPT Safe Native ZIP Inspector\nChecks Zip-Slip path attacks.".toByteArray(),
                "config/app.json" to """{"zipSlipProtected":true,"offline":true}""".toByteArray()
            )
        )
        mutableStateOf(ZipArchiverEngine.inspectZipBytes(sample).getOrDefault(emptyList()))
    }
    var statusText by remember { mutableStateOf("عرض أرشيف نموذجي آمن (أو اختر ملف .zip / اضغط ملفات جديدة)") }
    var lastZipFile by remember { mutableStateOf<File?>(null) }

    val openZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext Result.failure(IllegalStateException("تعذّر قراءة الملف"))
                    ZipArchiverEngine.inspectZipBytes(bytes)
                }
                res.fold(
                    onSuccess = {
                        entries = it
                        statusText = "✅ تم فحص الأرشيف بأمان (${it.size} عنصر)"
                    },
                    onFailure = {
                        statusText = "🚨 ${it.message}"
                    }
                )
            }
        }
    }

    val createZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val outFile = withContext(Dispatchers.IO) {
                    val items = uris.mapIndexedNotNull { idx, uri ->
                        val name = runCatching {
                            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (i >= 0) c.getString(i) else null
                                } else null
                            }
                        }.getOrNull() ?: "file_$idx"
                        val data = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@mapIndexedNotNull null
                        name to data
                    }
                    val zipBytes = ZipArchiverEngine.createZip(items)
                    val dir = File(ctx.cacheDir, "zips").apply { mkdirs() }
                    File(dir, "PrivaArchive_${System.currentTimeMillis()}.zip").apply { writeBytes(zipBytes) }
                }
                lastZipFile = outFile
                val inspected = withContext(Dispatchers.IO) {
                    ZipArchiverEngine.inspectZipBytes(outFile.readBytes()).getOrDefault(emptyList())
                }
                entries = inspected
                statusText = "✅ تم ضغط ${inspected.size} ملفات (${outFile.length() / 1024} KB)"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "📦 ضغط وفحص ZIP بأمان",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = { openZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
            ) { Text("📂 فحص ملف ZIP") }

            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = { createZipLauncher.launch("*/*") }
            ) { Text("🗜️ ضغط ملفات") }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = PrivaEmerald.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
            Text(statusText, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = PrivaEmerald)
        }

        lastZipFile?.let { zf ->
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", zf)
                    runCatching {
                        ctx.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                },
                                "مشاركة ملف ZIP"
                            )
                        )
                    }.onFailure { Toast.makeText(ctx, "تعذّر المشاركة", Toast.LENGTH_SHORT).show() }
                }
            ) { Text("📤 مشاركة ${zf.name}") }
        }

        entries.forEach { item ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            (if (item.isDirectory) "📁 " else "📄 ") + item.path,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${item.uncompressedBytes} B", style = MaterialTheme.typography.labelSmall, color = PrivaCyan)
                    }
                    if (item.textPreview.isNotBlank()) {
                        Text(item.textPreview, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
