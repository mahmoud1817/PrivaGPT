package com.privagpt.mobile.features.markdown

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.background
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.privagpt.mobile.features.pdfkit.PdfToolkitEngine
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import java.io.File
import java.io.FileOutputStream

@Composable
fun MarkdownStudioScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=Split Edit+Preview, 1=Full Preview
    var title by remember { mutableStateOf("ملخص المشروع") }
    var markdown by remember {
        mutableStateOf(
            "# خطة الإطلاق السريعة\n\n" +
                "> نسخة محلية منظمة وجاهزة للتصدير كـ **PDF** أو **HTML5**.\n\n" +
                "- [x] إعادة ترتيب الواجهة الرئيسية\n" +
                "- [ ] مراجعة أداء الاختبارات\n" +
                "- دعم الكود السريع:\n" +
                "```\nval ready = true\n```"
        )
    }

    val blocks = remember(markdown) { MarkdownStudioEngine.parseBlocks(markdown) }

    fun shareFile(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        runCatching {
            ctx.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "مشاركة المستند"
                )
            )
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
                    "✍️ Markdown Studio",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("✏️ تحرير ومعاينة") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("👁️ عرض كامل") })
        }

        if (tab == 0) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("العنوان") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = markdown,
                        onValueChange = { markdown = it },
                        label = { Text("نص Markdown (# عنوان، - قائمة، - [x] مهمة، ``` كود)") },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("👁️ المعاينة:", style = MaterialTheme.typography.labelMedium, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                blocks.forEach { block ->
                    when (block) {
                        is MdBlock.Heading -> Text(
                            text = block.text,
                            style = when (block.level) {
                                1 -> MaterialTheme.typography.titleLarge
                                2 -> MaterialTheme.typography.titleMedium
                                else -> MaterialTheme.typography.titleSmall
                            }.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.ExtraBold,
                            color = PrivaCyan
                        )
                        is MdBlock.Bullet -> {
                            val icon = when (block.checked) {
                                true -> "☑"
                                false -> "☐"
                                null -> "•"
                            }
                            Text("$icon ${block.text}", style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                        }
                        is MdBlock.Quote -> Text(
                            text = "❝ ${block.text}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(PrivaEmerald.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            fontStyle = FontStyle.Italic
                        )
                        is MdBlock.CodeBlock -> Text(
                            text = block.code,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        is MdBlock.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    val dir = File(ctx.cacheDir, "md_exports").apply { mkdirs() }
                    val f = File(dir, "PrivaMD_${System.currentTimeMillis()}.html")
                    f.writeText(MarkdownStudioEngine.toStandaloneHtml(markdown, title))
                    shareFile(f, "text/html")
                }
            ) { Text("🌐 تصدير HTML") }

            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    val dir = File(ctx.cacheDir, "md_exports").apply { mkdirs() }
                    val f = File(dir, PdfToolkitEngine.sanitizePdfFileName(title))
                    val pages = PdfToolkitEngine.paginateText(MarkdownStudioEngine.toPdfTextLines(markdown))
                        .ifEmpty { listOf(listOf(title)) }
                    val doc = PdfDocument()
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f }
                    pages.forEachIndexed { idx, lines ->
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, idx + 1).create())
                        var y = 48f
                        lines.forEach { ln ->
                            page.canvas.drawText(ln, 40f, y, paint)
                            y += 18f
                        }
                        doc.finishPage(page)
                    }
                    FileOutputStream(f).use { doc.writeTo(it) }
                    doc.close()
                    shareFile(f, "application/pdf")
                }
            ) { Text("📑 تصدير PDF") }
        }
    }
}
