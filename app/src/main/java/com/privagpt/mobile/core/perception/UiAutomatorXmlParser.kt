package com.privagpt.mobile.core.perception

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parses `uiautomator dump --compressed` XML returned by Shizuku `uid=2000`
 * for multi-step UI automation loops after actions mutate the screen.
 * Uses standard `DocumentBuilderFactory` so parsing works identically on Android and JVM tests.
 */
object UiAutomatorXmlParser {

    private const val MAX_NODES = 90
    private val BOUNDS_REGEX = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")

    fun parse(
        xml: String,
        redactSensitive: Boolean = true,
        customBlockedPackages: Set<String> = emptySet()
    ): ScreenSnapshot {
        val startMs = System.currentTimeMillis()
        val trimmed = xml.trim()
        if (trimmed.isBlank()) {
            return ScreenSnapshot(
                pkg = "unknown",
                ts = startMs,
                extractionMs = 0L,
                source = ScreenSource.SHIZUKU_UI_DUMP,
                nodes = emptyList()
            )
        }

        val nodes = ArrayList<ScreenNode>(48)
        var detectedPkg = "unknown"

        runCatching {
            val factory = DocumentBuilderFactory.newInstance()
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(trimmed)))
            val elements = doc.getElementsByTagName("node")

            for (i in 0 until elements.length) {
                if (nodes.size >= MAX_NODES) break
                val el = elements.item(i) as? Element ?: continue
                val pkg = el.getAttribute("package").orEmpty()
                if (detectedPkg == "unknown" && pkg.isNotBlank() && pkg != "com.android.systemui") {
                    detectedPkg = pkg
                }

                val text = el.getAttribute("text").trim().take(220).takeIf { it.isNotEmpty() }
                val desc = el.getAttribute("content-desc").trim().take(220).takeIf { it.isNotEmpty() }
                val resId = el.getAttribute("resource-id").substringAfterLast('/').takeIf { it.isNotBlank() }
                val cls = el.getAttribute("class").substringAfterLast('.').takeIf { it.isNotBlank() }
                val clickable = el.getAttribute("clickable") == "true"
                val scrollable = el.getAttribute("scrollable") == "true"
                val password = el.getAttribute("password") == "true"
                val editable = cls?.contains("EditText", ignoreCase = true) == true
                val boundsStr = el.getAttribute("bounds").orEmpty()
                val match = BOUNDS_REGEX.find(boundsStr)

                if (match != null && (clickable || editable || scrollable || text != null || desc != null)) {
                    val (l, t, r, b) = match.destructured
                    val cx = (l.toInt() + r.toInt()) / 2
                    val cy = (t.toInt() + b.toInt()) / 2
                    nodes.add(
                        ScreenNode(
                            id = resId,
                            cls = cls,
                            text = text,
                            desc = desc,
                            center = listOf(cx, cy),
                            clickable = clickable,
                            editable = editable,
                            scrollable = scrollable,
                            isPassword = password
                        )
                    )
                }
            }
        }

        val raw = ScreenSnapshot(
            pkg = detectedPkg,
            ts = System.currentTimeMillis(),
            extractionMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            source = ScreenSource.SHIZUKU_UI_DUMP,
            nodes = nodes
        )
        return PrivacyRedactor.redactSnapshot(raw, redactSensitive, customBlockedPackages)
    }
}
