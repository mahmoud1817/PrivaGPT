package com.privagpt.mobile.core.privacy

import com.privagpt.mobile.data.db.ToolKind
import java.util.Locale

/** External handoffs and opaque custom commands cannot promise PrivaGPT-local operation. */
internal fun toolRequiresExternalHandoff(tool: String, kind: String): Boolean = when (kind) {
    ToolKind.INTENT_URI, ToolKind.SHELL_TEMPLATE -> true
    ToolKind.BUILTIN -> tool.lowercase(Locale.ROOT) in setOf(
        "browser_search", "youtube_search", "open_url", "whatsapp_message", "telegram_message", "send_message", "run_shell"
    )
    else -> false
}
