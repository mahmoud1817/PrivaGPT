package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.ChatTurn

/** CPU baseline intentionally excludes packages named for ahead-of-time accelerator compilation. */
private val acceleratorMarker = Regex("(?:^|[._-])(?:npu|qualcomm|sm8\\d{3}|qcs\\d{4}|mtk)(?:[._-]|$)", RegexOption.IGNORE_CASE)
internal fun liteRtLooksAcceleratorOnly(fileName: String): Boolean = acceleratorMarker.containsMatchIn(fileName)

internal fun liteRtInput(contextBlock: String, userPrompt: String, window: Int, localChatContext: LocalChatContext? = null): String = buildString {
    // Context from files/screen is already scoped and marked upstream. Do not move it into a system message.
    val budget = (window / 2).coerceIn(256, 2400)
    val context = combineLocalAndOrdinaryContext(localChatContext, contextBlock, budget)
    if (context.isNotEmpty()) {
        append(context)
        append("\n\n")
    }
    append(userPrompt)
}

/** Keep only complete user/model pairs; strict model templates reject orphan assistant turns. */
internal fun liteRtHistory(input: List<ChatTurn>, window: Int): List<ChatTurn> {
    val output = ArrayDeque<Pair<ChatTurn, ChatTurn>>(4)
    val cap = (window / 8).coerceIn(64, 320)
    var user: ChatTurn? = null
    input.takeLast(12).forEach { turn ->
        if (turn.content.isBlank()) return@forEach
        when (turn.role) {
            ChatTurn.USER -> user = turn.copy(content = turn.content.take(cap))
            ChatTurn.ASSISTANT -> {
                user?.let {
                    if (output.size == 4) output.removeFirst()
                    output.addLast(it to turn.copy(content = turn.content.take(cap)))
                }
                user = null
            }
            else -> user = null
        }
    }
    return output.flatMap { listOf(it.first, it.second) }
}
