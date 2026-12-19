package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.features.screenportal.ScreenPortalHelper
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class CircledSelectionSummary(
    val combinedText: String,
    val topSearchQuery: String,
    val urls: List<String>,
    val phones: List<String>,
    val prices: List<String>,
    val matchedNodeCount: Int,
    val candidateChips: List<String> = emptyList()
)

/**
 * Pure Kotlin geometric hit-testing and entity extractor for Circle to Search gestures.
 */
object CircleSearchEngine {

    private val PAGER_NOISE_REGEX = Regex(
        """^(?:screen\s+\d+\s+of\s+\d+|page\s+\d+\s+of\s+\d+|الصفحة\s+\d+\s+من\s+\d+|\d+\s*/\s*\d+)$""",
        RegexOption.IGNORE_CASE
    )

    fun computeLassoBounds(
        points: List<LassoPoint>,
        screenW: Int,
        screenH: Int,
        minPaddingPx: Int = 12
    ): BoundingBoxPx? {
        if (points.isEmpty() || screenW <= 0 || screenH <= 0) return null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        points.forEach { p ->
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        val pad = minPaddingPx.coerceAtLeast(8)
        val left = (minX.roundToInt() - pad).coerceIn(0, max(0, screenW - 1))
        val top = (minY.roundToInt() - pad).coerceIn(0, max(0, screenH - 1))
        val right = (maxX.roundToInt() + pad).coerceIn(left + 1, screenW)
        val bottom = (maxY.roundToInt() + pad).coerceIn(top + 1, screenH)
        return BoundingBoxPx(left = left, top = top, right = right, bottom = bottom)
    }

    fun extractNodesInBounds(
        snapshot: ScreenSnapshot,
        box: BoundingBoxPx,
        edgeTolerancePx: Int = 14,
        screenW: Int = 1080,
        screenH: Int = 2400
    ): List<ScreenNode> {
        val tol = edgeTolerancePx.coerceAtLeast(0)
        val expandedLeft = box.left - tol
        val expandedTop = box.top - tol
        val expandedRight = box.right + tol
        val expandedBottom = box.bottom + tol
        val screenArea = max(1L, screenW.toLong() * screenH.toLong())

        val candidates = snapshot.nodes.filter { node ->
            val rawLabel = (node.text ?: node.desc)?.trim().orEmpty()
            if (rawLabel.isEmpty() || node.center.size < 2) return@filter false

            val b = node.bounds
            if (b != null && b.size == 4) {
                val nLeft = b[0]
                val nTop = b[1]
                val nRight = b[2]
                val nBottom = b[3]
                val nw = (nRight - nLeft).coerceAtLeast(0)
                val nh = (nBottom - nTop).coerceAtLeast(0)
                val nArea = nw.toLong() * nh.toLong()
                // Skip giant page/container nodes (e.g. "Screen 1 of 2" workspace wrappers)
                if (nArea > (screenArea * 0.32).toLong()) return@filter false
                if (nw > (screenW * 0.85) && nh > (screenH * 0.40)) return@filter false

                // Match when center lies inside expanded box OR small node intersects actual drawn box
                val cx = node.center[0]
                val cy = node.center[1]
                val centerHit = cx in expandedLeft..expandedRight && cy in expandedTop..expandedBottom
                val rectIntersect = nRight >= box.left && nLeft <= box.right &&
                    nBottom >= box.top && nTop <= box.bottom
                centerHit || rectIntersect
            } else {
                val cx = node.center[0]
                val cy = node.center[1]
                cx in expandedLeft..expandedRight && cy in expandedTop..expandedBottom
            }
        }

        val nonNoise = candidates.filterNot { node ->
            val lbl = (node.text ?: node.desc)?.trim().orEmpty()
            PAGER_NOISE_REGEX.matches(lbl)
        }
        val effective = nonNoise.ifEmpty { candidates }

        return effective.sortedWith(
            compareBy<ScreenNode> { node ->
                val dx = node.center[0] - box.centerX
                val dy = node.center[1] - box.centerY
                abs(dx) + abs(dy)
            }.thenBy { node ->
                val b = node.bounds
                if (b != null && b.size == 4) {
                    (b[2] - b[0]).coerceAtLeast(1).toLong() * (b[3] - b[1]).coerceAtLeast(1).toLong()
                } else {
                    10_000L
                }
            }
        )
    }

    /** Real selections do not use the older bounding-box tolerance (demo only). */
    internal fun extractNodesInSelection(
        snapshot: ScreenSnapshot,
        selection: CircleSelectionGeometry,
        screenW: Int,
        screenH: Int
    ): List<ScreenNode> {
        val screenArea = screenW.toLong() * screenH
        return snapshot.nodes.mapNotNull { node ->
            val text = node.text?.trim()?.takeIf(String::isNotEmpty) ?: node.desc?.trim().orEmpty()
            if (node.isPassword || text.isBlank() || PAGER_NOISE_REGEX.matches(text)) return@mapNotNull null
            val b = node.bounds?.takeIf { it.size == 4 } ?: return@mapNotNull null
            val box = BoundingBoxPx(b[0], b[1], b[2], b[3])
            if (box.left < 0 || box.top < 0 || box.right > screenW || box.bottom > screenH) return@mapNotNull null
            val w = box.right - box.left
            val h = box.bottom - box.top
            if (w <= 0 || h <= 0 || w.toLong() * h > screenArea * 0.32 ||
                (w > screenW * 0.85 && h > screenH * 0.40) || !selection.containsRect(box)
            ) return@mapNotNull null
            node
        }
    }

    /**
     * Live interactive extraction: prefers strictly enclosed UI nodes when circling a discrete icon,
     * and falls back to bounding-box intersection/center-hit when circling full-width text lines or paragraphs.
     */
    internal fun extractSmartCircledNodes(
        snapshot: ScreenSnapshot,
        selection: CircleSelectionGeometry,
        screenW: Int,
        screenH: Int
    ): List<ScreenNode> {
        val strict = extractNodesInSelection(snapshot, selection, screenW, screenH)
        if (strict.isNotEmpty()) return strict
        return extractNodesInBounds(
            snapshot = snapshot.copy(nodes = snapshot.nodes.filterNot { it.isPassword }),
            box = selection.overlayBounds,
            edgeTolerancePx = 18,
            screenW = screenW,
            screenH = screenH
        )
    }

    /** Stable label geometry on both sides of the screenshot, not merely a matching package name. */
    internal fun stableCircleLabels(before: ScreenSnapshot, after: ScreenSnapshot): ScreenSnapshot? {
        if (before.pkg != after.pkg || before.title != after.title) return null
        val previous = before.nodes.toHashSet()
        return after.copy(nodes = after.nodes.filter(previous::contains))
    }

    fun summarizeCircledContent(nodes: List<ScreenNode>, fallbackPkg: String = "screen"): CircledSelectionSummary {
        fun label(n: ScreenNode) = n.text?.trim()?.takeIf(String::isNotEmpty)
            ?: n.desc?.trim()?.takeIf(String::isNotEmpty)
        val rawPieces = nodes.mapNotNull(::label).distinct()
        val pieces = rawPieces.filterNot { PAGER_NOISE_REGEX.matches(it) }
        // Copy all selected labels rather than the nearest candidate. Order them by reading position.
        val rtl = pieces.sumOf { text -> text.count { it in '\u0600'..'\u06FF' } } >
            pieces.sumOf { text -> text.count { it.isLetter() && it !in '\u0600'..'\u06FF' } }
        val combined = nodes.sortedWith(compareBy<ScreenNode> { it.center.getOrNull(1) ?: 0 }
            .thenBy { (it.center.firstOrNull() ?: 0) * if (rtl) -1 else 1 })
            .distinctBy { label(it) to it.center }
            .mapNotNull(::label)
            .filterNot { PAGER_NOISE_REGEX.matches(it) }
            .joinToString("\n")
        val fakeSnap = ScreenSnapshot(
            pkg = fallbackPkg,
            ts = 0L,
            extractionMs = 1L,
            source = com.privagpt.mobile.core.perception.ScreenSource.ASSIST_STRUCTURE,
            nodes = nodes
        )
        val entities = ScreenPortalHelper.extractStructuredOffline(fakeSnap)
        val topQuery = when {
            entities.urls.isNotEmpty() -> entities.urls.first()
            pieces.isNotEmpty() -> pieces.first()
            else -> ""
        }
        return CircledSelectionSummary(
            combinedText = combined,
            topSearchQuery = topQuery,
            urls = entities.urls,
            phones = entities.phones,
            prices = entities.prices,
            matchedNodeCount = pieces.size,
            candidateChips = pieces.take(6)
        )
    }
}
