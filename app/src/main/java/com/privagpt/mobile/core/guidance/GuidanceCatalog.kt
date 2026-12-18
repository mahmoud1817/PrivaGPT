package com.privagpt.mobile.core.guidance

import com.privagpt.mobile.core.security.ApiPreset

data class GuidanceLink(
    val title: String,
    val subtitle: String,
    val url: String
)

data class PermissionRationale(
    val key: String,
    val title: String,
    val whyNeeded: String,
    val canRevokeNote: String
)

data class TroubleshootingTip(
    val title: String,
    val detail: String
)

/**
 * Bundled, zero-network contextual guidance layer (small local text with offline fallback).
 * Teaches users trade-offs, permission rationales, API key origins, and OEM reliability tips
 * without overwhelming them or requiring network access.
 */
object GuidanceCatalog {

    const val LOCAL_VS_CLOUD_SUMMARY =
        "Local models keep 100% of your commands and screen text on your phone with zero API cost and full offline operation, " +
            "but use more RAM/battery and run slower on entry devices. Cloud APIs give fast flagship reasoning on any phone (even 3 GB RAM), " +
            "at the cost of sending redacted commands/screen text to your chosen provider. Hybrid runs quick commands locally and escalates hard tasks to Cloud."

    const val AGENT_CONSENT_SUMMARY =
        "PrivaGPT only observes the screen or acts on your phone when you explicitly ask it to. " +
            "Passwords, OTPs, payment cards, banking apps, and Android secure/sensitive fields are redacted by default. " +
            "Tool settings control which actions require confirmation, " +
            "and a visible Emergency Stop button is always 1 tap away while the agent is acting."

    const val OPTIONAL_MODULES_NOTE =
        "Live Subtitles and Call Translator are optional on-demand modules and never required for the core assistant. " +
            "Android restricts direct voice-call audio capture on non-system apps, so Call Translator uses speakerphone + microphone acoustic gating. " +
            "Media Subtitles uses Android MediaProjection (where permitted by the playing app) or microphone fallback."

    fun apiKeyHelpForPreset(preset: ApiPreset): GuidanceLink? = when (preset) {
        ApiPreset.GEMINI_OPENAI -> GuidanceLink(
            title = "Google AI Studio API keys",
            subtitle = "Free & paid keys from Google AI Studio",
            url = "https://aistudio.google.com/apikey"
        )
        ApiPreset.OPENAI -> GuidanceLink(
            title = "Get an OpenAI API key",
            subtitle = "Manage keys in the OpenAI Developer Platform",
            url = "https://platform.openai.com/api-keys"
        )
        ApiPreset.OPENROUTER -> GuidanceLink(
            title = "Get an OpenRouter API key",
            subtitle = "One key for Gemini, Claude, GPT, Llama & Qwen",
            url = "https://openrouter.ai/keys"
        )
        ApiPreset.GROQ -> GuidanceLink(
            title = "Get a Groq API key",
            subtitle = "Fast Llama inference & Whisper speech-to-text",
            url = "https://console.groq.com/keys"
        )
        ApiPreset.LOCAL_OLLAMA -> null
    }

    val PERMISSION_RATIONALES: List<PermissionRationale> = listOf(
        PermissionRationale(
            key = "accessibility",
            title = "Accessibility Service",
            whyNeeded = "Reads a compact UI tree (<5ms) of the active app and performs taps, scrolling, and text entry when you ask the assistant to act.",
            canRevokeNote = "Toggle off anytime in Android Accessibility settings."
        ),
        PermissionRationale(
            key = "overlay",
            title = "Display Over Other Apps",
            whyNeeded = "Shows the persistent Acting Indicator + 1-tap Emergency STOP pill over other apps, plus the optional Floating Portal & Live Subtitles.",
            canRevokeNote = "Revoke anytime in App Settings -> Display over other apps."
        ),
        PermissionRationale(
            key = "microphone",
            title = "Microphone",
            whyNeeded = "Used only when you tap voice input, Live Subtitles (mic mode), or Call Translator. Never records passively in the background.",
            canRevokeNote = "Revoke anytime in App Settings -> Permissions."
        ),
        PermissionRationale(
            key = "contacts",
            title = "Contacts (Optional)",
            whyNeeded = "Resolves a contact's phone number when you ask to message someone on WhatsApp (still asks your confirmation before sending).",
            canRevokeNote = "Optional — revoke anytime in App Settings -> Permissions."
        ),
        PermissionRationale(
            key = "notifications",
            title = "Notifications",
            whyNeeded = "Displays the ongoing foreground indicator and Emergency Stop action while the agent or overlays are active.",
            canRevokeNote = "Manage anytime in App Settings -> Notifications."
        ),
        PermissionRationale(
            key = "battery",
            title = "Unrestricted Battery (OEMs)",
            whyNeeded = "Prevents aggressive skins (Honor MagicOS, Xiaomi MIUI/HyperOS, Samsung OneUI) from killing the Accessibility service or long local runs.",
            canRevokeNote = "Change anytime in App Settings -> Battery."
        )
    )

    val TROUBLESHOOTING_TIPS: List<TroubleshootingTip> = listOf(
        TroubleshootingTip(
            title = "Accessibility Service keeps turning off (MagicOS / MIUI / OneUI)",
            detail = "Set PrivaGPT battery usage to 'Unrestricted' / 'Manual manage' (Allow auto-launch & run in background) and lock PrivaGPT in Recents."
        ),
        TroubleshootingTip(
            title = "Local model feels slow or phone gets warm",
            detail = "Check available RAM and reduce the context length if appropriate."
        ),
        TroubleshootingTip(
            title = "Model won't fit in free RAM",
            detail = "Close heavy background apps (or use reversible AI RAM Boost if Shizuku is bound), or switch to Cloud API / Hybrid mode."
        ),
        TroubleshootingTip(
            title = "100% Offline Mode",
            detail = "Select Mode 1 (Local GGUF) with a downloaded .gguf model. PrivaGPT makes zero network calls during local chat, RAG, or agent execution."
        )
    )

    val ECOSYSTEM_LINKS: List<GuidanceLink> = listOf(
        GuidanceLink(
            title = "Google AI Studio (Gemini Keys)",
            subtitle = "aistudio.google.com/apikey",
            url = "https://aistudio.google.com/apikey"
        ),
        GuidanceLink(
            title = "OpenAI API Keys",
            subtitle = "platform.openai.com/api-keys",
            url = "https://platform.openai.com/api-keys"
        ),
        GuidanceLink(
            title = "LiteRT-LM Overview",
            subtitle = "Next-gen on-device runtime target for future plugins",
            url = "https://ai.google.dev/edge/litert-lm/overview"
        ),
        GuidanceLink(
            title = "Google AI Edge Gallery",
            subtitle = "Open-source on-device AI reference benchmarks",
            url = "https://github.com/google-ai-edge/gallery"
        )
    )
}
