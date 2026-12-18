package com.privagpt.mobile.features.chat

import android.content.Context
import android.content.Intent
import com.privagpt.mobile.ui.theme.AppLocale

internal object AiAppLauncher {
    fun reply(context: Context, command: AiAppLaunchOnly.Command): String = when (command) {
        AiAppLaunchOnly.Command.NoHandoff -> AppLocale.pick(
            "لا ينقل بريفا الرسائل إلى تطبيقات الذكاء الأخرى. اطلب فتح التطبيق فقط واكتب رسالتك فيه.",
            "PrivaGPT does not forward messages to other AI apps. Ask to open the app and type there.", context
        )
        is AiAppLaunchOnly.Command.Open -> {
            val target = command.target
            val opened = runCatching {
                val component = context.packageManager.getLaunchIntentForPackage(target.packageName)?.component
                    ?.takeIf { it.packageName == target.packageName } ?: return@runCatching false
                // Construct a fresh intent. No extras, URI, clip data, text, transcript, or grant flags.
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (opened) AppLocale.pick(
                "فُتح ${target.label} دون نقل أي نص.", "Opened ${target.label} without transferring text.", context
            ) else AppLocale.pick(
                "تعذّر فتح ${target.label}. تأكد من تثبيته وحاول مرة أخرى.",
                "Could not open ${target.label}. Check that it is installed and try again.", context
            )
        }
    }
}
