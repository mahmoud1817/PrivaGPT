package com.privagpt.mobile.ai.rag

import com.privagpt.mobile.data.db.RagSourcePartEntity

internal fun splitSourceParagraphs(source: String): List<String> = source
    .replace("\r\n", "\n").replace('\r', '\n')
    .split(Regex("\n[ \t]*\n+")).map(String::trim).filter(String::isNotEmpty)

/** Room CursorWindow reads each piece comfortably; concatenate without changing text. */
internal fun sourceParts(index: Int, paragraph: String, page: Int? = null): List<RagSourcePartEntity> = buildList {
    var start = 0
    var part = 0
    while (start < paragraph.length) {
        var end = (start + 16_384).coerceAtMost(paragraph.length)
        if (end < paragraph.length && paragraph[end - 1].isHighSurrogate() && paragraph[end].isLowSurrogate()) end--
        add(RagSourcePartEntity(0L, index, part++, paragraph.substring(start, end), page))
        start = end
    }
}
