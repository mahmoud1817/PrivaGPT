package com.privagpt.mobile.features.chat

import com.privagpt.mobile.core.hardware.PreferredAiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiAppLaunchOnlyTest {
    @Test fun bareCommandsResolveToInstalledAppTargetsOnly() {
        for (command in listOf("افتح شات جي بي تي", "افتح تطبيق شات جي بي تي", "Open ChatGPT app")) {
            assertEquals(AiAppLaunchOnly.Command.Open(AiAppLaunchOnly.Target.CHATGPT), AiAppLaunchOnly.parse(command))
        }
        for (command in listOf("افتح جيميناي", "ممكن افتح جيميني؟", "open the Gemini app")) {
            assertEquals(AiAppLaunchOnly.Command.Open(AiAppLaunchOnly.Target.GEMINI), AiAppLaunchOnly.parse(command))
        }
    }

    @Test fun bridgeLikeOperationsNeverResolveToAnAppOpenOrPromptDispatch() {
        for (command in listOf(
            "open gemini app and ask him to gen a tree img", "Open ChatGPT: private text",
            "افتح جيميني وابعت له السؤال", "ابعت له الرسالة لجيميني", "اطلب من شات جي بي تي يكتب الرد",
            "open ChatGPT! paste the following prompt"
        )) assertEquals(command, AiAppLaunchOnly.Command.NoHandoff, AiAppLaunchOnly.parse(command))
    }

    @Test fun noAccidentalLaunchFromOrdinaryChatOrOtherAppCommands() {
        for (command in listOf("هل جيميني أفضل؟", "ما تفتحش شات جي بي تي", "افتح واتساب", "Gemini", "https://chatgpt.com", "When can I open ChatGPT?", "send \"Gemini works\" in Telegram saved messages")) {
            assertNull(command, AiAppLaunchOnly.parse(command))
        }
    }

    @Test fun oldModeNeverMigratesToCloudWhileExistingRoutesKeepTheirSelection() {
        assertEquals(PreferredAiMode.LOCAL_GGUF, PreferredAiMode.fromStoredPreference("APP_BRIDGE"))
        assertEquals(PreferredAiMode.LOCAL_GGUF, PreferredAiMode.fromStoredPreference("unknown"))
        assertEquals(PreferredAiMode.CLOUD_OPENAI, PreferredAiMode.fromStoredPreference(null))
        PreferredAiMode.entries.forEach { assertEquals(it, PreferredAiMode.fromStoredPreference(it.name)) }
        assertEquals(3, PreferredAiMode.entries.size)
    }
}
