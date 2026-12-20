package com.privagpt.mobile.features.directchat

import android.annotation.SuppressLint
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Headless full-page URL-to-PDF exporter that works reliably both in foreground
 * and from scheduled background alarms (including locked screens and strict OEMs like Honor MagicOS).
 *
 * Strategy:
 * 1. Load the URL in an offscreen software-rendered WebView (full JS + CSS + images), verify
 *    the rendered canvas is non-blank, and export multi-page A4 vector PDF.
 * 2. If offscreen WebView canvas is blank on a specific WebView build, extract the live rendered
 *    DOM title + body text (or fetch HTML over HTTP as fallback) and render a clean multi-page
 *    formatted text PDF with Arabic/English RTL+LTR support.
 */
object WebPagePdfExporter {
    private const val TAG = "PrivaWebPdf"
    private const val PAGE_WIDTH = 1080
    private const val PAGE_HEIGHT = 1528 // A4 portrait ratio (1 : 1.4148)
    private const val MAX_PAGES = 12

    data class ExportResult(
        val success: Boolean,
        val message: String,
        val savedPath: String = "",
        val contentUri: String = "",
        val pageCount: Int = 0
    )

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun exportUrlToPdf(
        context: Context,
        rawUrl: String,
        folder: String = ""
    ): ExportResult {
        fun blockedExport() = ExportResult(
            success = false,
            message = AppLocale.pick(
                "الوضع المحلي فقط يمنع تحميل صفحات الويب لتصديرها إلى PDF.",
                "Local-only mode blocks loading web pages for PDF export.",
                context
            )
        )
        if (PrivacyFirewall.deny("web_pdf")) return blockedExport()
        val url = rawUrl.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
        }
        val appCtx = context.applicationContext
        val hostSlug = runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.") }
            .getOrDefault("page")
            .replace(Regex("""[^\p{L}\p{N}_-]+"""), "_")
            .trim('_')
            .take(36)
            .ifBlank { "page" }
        val fileName = "PrivaGPT_${hostSlug}_${System.currentTimeMillis()}.pdf"

        // Stage 1: Offscreen WebView load + render
        var domTitle = ""
        var domText = ""
        var renderedDoc: PdfDocument? = null
        var renderedPages = 0

        try {
            val webOutcome = renderViaOffscreenWebView(appCtx, url)
            domTitle = webOutcome.title
            domText = webOutcome.extractedText
            if (webOutcome.document != null && webOutcome.pageCount > 0) {
                renderedDoc = webOutcome.document
                renderedPages = webOutcome.pageCount
            }
        } catch (t: Throwable) {
            Log.w(TAG, "offscreen webview export failed: ${t.javaClass.simpleName}")
        }

        // Stage 2: Clean multi-page formatted text PDF fallback if offscreen WebView canvas was blank or errored
        if (renderedDoc == null) {
            var textBody = domText
            var title = domTitle
            if (textBody.length < 40) {
                val fetched = withContext(Dispatchers.IO) {
                    if (PrivacyFirewall.deny("web_pdf")) null else fetchPlainTextFallback(url)
                }
                if (PrivacyFirewall.isBlocked()) return blockedExport()
                if (fetched != null) {
                    if (title.isBlank()) title = fetched.first
                    if (fetched.second.length > textBody.length) textBody = fetched.second
                }
            }
            if (textBody.isBlank()) {
                return ExportResult(
                    success = false,
                    message = AppLocale.pick(
                        "تعذّر تحميل محتوى الرابط ($url) لتحويله إلى PDF. تأكد من الاتصال بالإنترنت وصحة الرابط.",
                        "Couldn't load '$url' to export as PDF. Check your internet connection and URL.",
                        appCtx
                    )
                )
            }
            val textPdf = buildFormattedTextPdf(title.ifBlank { hostSlug }, url, textBody)
            renderedDoc = textPdf.first
            renderedPages = textPdf.second
        }

        val saved = withContext(Dispatchers.IO) {
            try {
                ScreenCaptureMacro.savePdfDocument(appCtx, renderedDoc, fileName, folder)
            } finally {
                runCatching { renderedDoc.close() }
            }
        }

        return if (saved.success) {
            Log.i(TAG, "url_pdf_saved pages=$renderedPages")
            ExportResult(
                success = true,
                message = AppLocale.pick(
                    "✅ تم تحويل الصفحة ($url) إلى PDF ($renderedPages صفحة) وحفظه في:\n${saved.displayPath}",
                    "✅ Exported ($url) to PDF ($renderedPages page(s)) and saved to:\n${saved.displayPath}",
                    appCtx
                ),
                savedPath = saved.displayPath,
                contentUri = saved.contentUri,
                pageCount = renderedPages
            )
        } else {
            ExportResult(
                success = false,
                message = AppLocale.pick(
                    "تعذّر حفظ ملف PDF في المجلد المطلوب (${folder.ifBlank { "Download" }}).",
                    "Failed to save PDF to target folder (${folder.ifBlank { "Download" }}).",
                    appCtx
                )
            )
        }
    }

    private data class WebRenderOutcome(
        val document: PdfDocument?,
        val pageCount: Int,
        val title: String,
        val extractedText: String
    )

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderViaOffscreenWebView(appCtx: Context, url: String): WebRenderOutcome {
        return withContext(Dispatchers.Main) {
            runCatching { WebView.enableSlowWholeDocumentDraw() }
            val webView = WebView(appCtx)
            try {
                webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                webView.setBackgroundColor(Color.WHITE)
                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    loadsImagesAutomatically = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }

                val pageLoaded = CompletableDeferred<Boolean>()
                var mainFrameFailed = false

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        // Local-only can be enabled while the offscreen page is still loading.
                        if (PrivacyFirewall.isBlocked()) return WebResourceResponse("text/plain", "UTF-8", null)
                        return null
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (!loadedUrl.isNullOrBlank() && loadedUrl != "about:blank" && !pageLoaded.isCompleted) {
                            pageLoaded.complete(true)
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            mainFrameFailed = true
                            if (!pageLoaded.isCompleted) pageLoaded.complete(false)
                        }
                    }
                }

                // Initial layout at A4 page width so viewport & media queries compute cleanly
                val widthSpec = View.MeasureSpec.makeMeasureSpec(PAGE_WIDTH, View.MeasureSpec.EXACTLY)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(PAGE_HEIGHT, View.MeasureSpec.EXACTLY)
                webView.measure(widthSpec, heightSpec)
                webView.layout(0, 0, PAGE_WIDTH, PAGE_HEIGHT)

                if (PrivacyFirewall.deny("web_pdf")) return@withContext WebRenderOutcome(null, 0, "", "")
                webView.loadUrl(url)
                val finished = withTimeoutOrNull(18_000L) { pageLoaded.await() } ?: false
                if (!finished || mainFrameFailed) {
                    Log.w(TAG, "webview load incomplete finished=$finished failed=$mainFrameFailed")
                    return@withContext WebRenderOutcome(null, 0, "", "")
                }

                // Allow async JS/CSS/webfonts/images to finish painting
                delay(1_500L)

                val title = webView.title.orEmpty().trim()
                val extractedText = evalJsString(
                    webView,
                    "(function(){ return document.body ? (document.body.innerText || '') : ''; })()"
                )
                val scrollHeightCss = evalJsString(
                    webView,
                    "String(Math.max(document.body ? document.body.scrollHeight : 0, document.documentElement ? document.documentElement.scrollHeight : 0))"
                ).toIntOrNull() ?: 0

                val density = appCtx.resources.displayMetrics.density.coerceAtLeast(1f)
                val contentHeightPx = maxOf(
                    (webView.contentHeight * webView.scale).toInt(),
                    (scrollHeightCss * density).toInt(),
                    PAGE_HEIGHT
                ).coerceIn(PAGE_HEIGHT, PAGE_HEIGHT * MAX_PAGES)

                val fullHeightSpec = View.MeasureSpec.makeMeasureSpec(contentHeightPx, View.MeasureSpec.EXACTLY)
                webView.measure(widthSpec, fullHeightSpec)
                webView.layout(0, 0, PAGE_WIDTH, contentHeightPx)
                delay(350L)

                // Verify that software draw actually painted non-white pixels (guards against OEM WebView blank draw)
                val hasVisiblePixels = probeCanvasHasContent(webView, PAGE_WIDTH, minOf(contentHeightPx, PAGE_HEIGHT))
                if (!hasVisiblePixels) {
                    Log.i(TAG, "offscreen webview draw was blank; falling back to formatted DOM text PDF (chars=${extractedText.length})")
                    return@withContext WebRenderOutcome(null, 0, title, extractedText)
                }

                val pageCount = ((contentHeightPx + PAGE_HEIGHT - 1) / PAGE_HEIGHT).coerceIn(1, MAX_PAGES)
                val doc = PdfDocument()
                for (i in 0 until pageCount) {
                    val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, i + 1).create()
                    val page = doc.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.save()
                    canvas.translate(0f, -(i * PAGE_HEIGHT).toFloat())
                    webView.draw(canvas)
                    canvas.restore()
                    doc.finishPage(page)
                }
                WebRenderOutcome(doc, pageCount, title, extractedText)
            } finally {
                runCatching {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.destroy()
                }
            }
        }
    }

    private suspend fun evalJsString(webView: WebView, script: String): String {
        val deferred = CompletableDeferred<String>()
        webView.evaluateJavascript(script) { raw ->
            val decoded = if (raw.isNullOrBlank() || raw == "null") {
                ""
            } else {
                runCatching { JSONTokener(raw).nextValue()?.toString().orEmpty() }.getOrDefault(raw.trim('"'))
            }
            if (!deferred.isCompleted) deferred.complete(decoded.trim())
        }
        return withTimeoutOrNull(3_000L) { deferred.await() }.orEmpty()
    }

    private fun probeCanvasHasContent(webView: WebView, width: Int, height: Int): Boolean {
        val probeW = 240
        val probeH = 340
        val bmp = Bitmap.createBitmap(probeW, probeH, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            canvas.scale(probeW.toFloat() / width.toFloat(), probeH.toFloat() / height.toFloat())
            webView.draw(canvas)
            var nonWhite = 0
            val total = (probeW / 4) * (probeH / 4)
            for (y in 0 until probeH step 4) {
                for (x in 0 until probeW step 4) {
                    val px = bmp.getPixel(x, y)
                    if (Color.red(px) < 245 || Color.green(px) < 245 || Color.blue(px) < 245) {
                        nonWhite++
                    }
                }
            }
            nonWhite.toFloat() / total.coerceAtLeast(1).toFloat() > 0.002f
        } catch (_: Throwable) {
            false
        } finally {
            bmp.recycle()
        }
    }

    private fun fetchPlainTextFallback(urlString: String): Pair<String, String>? = runCatching {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
        }
        try {
            if (conn.responseCode !in 200..399) return@runCatching null
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val title = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                .orEmpty()
            val cleaned = html
                .replace(Regex("""<(script|style|noscript|svg|header|footer|nav)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                .replace(Regex("""</?(p|div|br|li|h[1-6]|tr|article|section)[^>]*>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""<[^>]+>"""), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(Regex("""[ \t]+"""), " ")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
            title to cleaned
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    internal fun buildFormattedTextPdf(title: String, url: String, bodyText: String): Pair<PdfDocument, Int> {
        val doc = PdfDocument()
        val margin = 68f
        val contentWidth = (PAGE_WIDTH - margin * 2).toInt()
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 24, 38)
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 102, 120)
            textSize = 24f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 35, 45)
            textSize = 28f
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(215, 222, 232)
            strokeWidth = 2f
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val safeBody = bodyText.trim().take(28_000)
        val fullLayout = StaticLayout.Builder
            .obtain(safeBody, 0, safeBody.length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(8f, 1.15f)
            .build()

        var lineIdx = 0
        var pageNum = 0
        while (lineIdx < fullLayout.lineCount && pageNum < MAX_PAGES) {
            pageNum++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
            val page = doc.startPage(info)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var cursorY = margin
            if (pageNum == 1) {
                val titleLayout = StaticLayout.Builder
                    .obtain(title.take(140), 0, title.take(140).length, titlePaint, contentWidth)
                    .setLineSpacing(4f, 1.1f)
                    .build()
                canvas.save()
                canvas.translate(margin, cursorY)
                titleLayout.draw(canvas)
                canvas.restore()
                cursorY += titleLayout.height + 16f

                val metaLine = "$url  •  $timestamp"
                val metaLayout = StaticLayout.Builder
                    .obtain(metaLine, 0, metaLine.length, metaPaint, contentWidth)
                    .build()
                canvas.save()
                canvas.translate(margin, cursorY)
                metaLayout.draw(canvas)
                canvas.restore()
                cursorY += metaLayout.height + 20f

                canvas.drawLine(margin, cursorY, PAGE_WIDTH - margin, cursorY, dividerPaint)
                cursorY += 28f
            }

            val bottomLimit = PAGE_HEIGHT - margin - 40f
            val startLine = lineIdx
            val startTop = fullLayout.getLineTop(startLine)
            while (lineIdx < fullLayout.lineCount) {
                val lineBottom = fullLayout.getLineBottom(lineIdx)
                if (cursorY + (lineBottom - startTop) > bottomLimit && lineIdx > startLine) break
                lineIdx++
            }
            val clipHeight = (fullLayout.getLineBottom(lineIdx - 1) - startTop).toFloat()
            canvas.save()
            canvas.clipRect(margin, cursorY, PAGE_WIDTH - margin, cursorY + clipHeight)
            canvas.translate(margin, cursorY - startTop)
            fullLayout.draw(canvas)
            canvas.restore()

            val footer = "PrivaGPT • Page $pageNum"
            canvas.drawText(footer, margin, PAGE_HEIGHT - 32f, metaPaint)
            doc.finishPage(page)
        }
        return doc to pageNum.coerceAtLeast(1)
    }
}
