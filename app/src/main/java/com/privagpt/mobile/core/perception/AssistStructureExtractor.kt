package com.privagpt.mobile.core.perception

import android.app.assist.AssistStructure
import android.os.SystemClock
import android.view.View

/**
 * Extracts a token-minimized, privacy-redacted [ScreenSnapshot] from [AssistStructure] in < 15ms.
 */
object AssistStructureExtractor {

    private const val MAX_NODES = 90
    private const val MAX_TEXT_CHARS = 220

    fun extract(
        structure: AssistStructure?,
        redactSensitive: Boolean = true,
        customBlockedPackages: Set<String> = emptySet()
    ): ScreenSnapshot {
        val startNs = SystemClock.elapsedRealtimeNanos()
        if (structure == null || structure.windowNodeCount == 0) {
            return ScreenSnapshot(
                pkg = "unknown",
                ts = System.currentTimeMillis(),
                extractionMs = 0L,
                source = ScreenSource.ASSIST_STRUCTURE,
                nodes = emptyList()
            )
        }

        val collected = ArrayList<ScreenNode>(48)
        var topPkg = structure.activityComponent?.packageName ?: "unknown"
        var windowTitle = ""

        val windowCount = structure.windowNodeCount
        for (i in 0 until windowCount) {
            if (collected.size >= MAX_NODES) break
            val win = structure.getWindowNodeAt(i)
            val titleStr = win.title?.toString()?.trim().orEmpty()
            if (windowTitle.isBlank() && titleStr.isNotBlank()) {
                windowTitle = titleStr
            }
            val root = win.rootViewNode ?: continue
            if (topPkg == "unknown" && !root.idPackage.isNullOrBlank()) {
                topPkg = root.idPackage!!
            }
            traverseNode(
                node = root,
                offsetX = win.left,
                offsetY = win.top,
                out = collected
            )
        }

        val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val raw = ScreenSnapshot(
            pkg = topPkg,
            title = windowTitle,
            ts = System.currentTimeMillis(),
            extractionMs = elapsedMs,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = collected
        )
        return PrivacyRedactor.redactSnapshot(raw, redactSensitive, customBlockedPackages)
    }

    private fun traverseNode(
        node: AssistStructure.ViewNode,
        offsetX: Int,
        offsetY: Int,
        out: MutableList<ScreenNode>
    ) {
        if (out.size >= MAX_NODES) return
        if (node.visibility != View.VISIBLE) return
        if (node.isAssistBlocked) return

        val absLeft = offsetX + node.left
        val absTop = offsetY + node.top
        val width = node.width
        val height = node.height

        val text = node.text?.toString()?.trim()?.take(MAX_TEXT_CHARS)?.takeIf { it.isNotEmpty() }
        val desc = node.contentDescription?.toString()?.trim()?.take(MAX_TEXT_CHARS)?.takeIf { it.isNotEmpty() }
        val idEntry = node.idEntry?.takeIf { it.isNotBlank() }
        val isPassword = PrivacyRedactor.isPasswordInputType(node.inputType)
        val isEditable = node.className?.contains("EditText", ignoreCase = true) == true ||
            (node.inputType != 0 && !node.isClickable)
        val isScrollableContainer = node.scrollX != 0 || node.scrollY != 0 ||
            node.className?.let {
                it.contains("ScrollView", ignoreCase = true) ||
                    it.contains("RecyclerView", ignoreCase = true) ||
                    it.contains("ListView", ignoreCase = true) ||
                    it.contains("ViewPager", ignoreCase = true)
            } == true
        val isInteresting = node.isClickable || isEditable || isScrollableContainer ||
            text != null || desc != null

        if (isInteresting && width > 0 && height > 0) {
            val centerX = absLeft + width / 2
            val centerY = absTop + height / 2
            val shortClass = node.className?.substringAfterLast('.')?.takeIf { it.isNotBlank() }

            out.add(
                ScreenNode(
                    id = idEntry,
                    cls = shortClass,
                    text = text,
                    desc = desc,
                    center = listOf(centerX, centerY),
                    clickable = node.isClickable,
                    editable = isEditable,
                    scrollable = isScrollableContainer,
                    isPassword = isPassword,
                    bounds = listOf(absLeft, absTop, absLeft + width, absTop + height)
                )
            )
        }

        val childCount = node.childCount
        val childBaseX = absLeft - node.scrollX
        val childBaseY = absTop - node.scrollY
        for (i in 0 until childCount) {
            if (out.size >= MAX_NODES) break
            node.getChildAt(i)?.let { child ->
                traverseNode(child, childBaseX, childBaseY, out)
            }
        }
    }
}
