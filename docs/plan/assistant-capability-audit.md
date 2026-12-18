# Assistant capability audit (staged)

Source and automated QA only. “Routed” means the entry reaches implementation in source, not that a phone, provider, or Android permission has been exercised. The Assistant page has six expandable task groups and bilingual search. The **33** in the old page was the count of a separate Everyday Utilities catalog, not 33 assistant cards; that catalog and its existing keys remain available. The redundant Writing Assistant listing was merged into Notes, without removing the old routing key or System text-processing entry. Existing deep links remain in the original catalog. No new APK until explicitly authorized.

| Group | Assistant tool | Entry and current limits |
|---|---|---|
| Translations | Screen translation | `flagship_screen_translate`; opens ScreenTranslateScreen; overlay/Accessibility required on target screen. Language/handler and protected-window checks pending on phone. |
| Translations | Media & mic subtitles | `flagship_live_subtitles`; studio routes to live supported audio/mic or imported-file transcribe/translate. Model setup and capture permissions differ; protected playback can refuse. |
| Translations | Turn-by-turn interpreter | `flagship_call_interpreter`; deliberate mic turns or typed TTS. Not access to carrier/third-party call PCM. Also linked from Calls. |
| Translations | PrivaGPT keyboard | Opens Android IME setup and picker; direct typing works without a model. Optional local translation remains review-and-insert only. |
| Calls | In-app voice call | InAppCallActivity; experimental foreground two-device WebRTC audio with a configured trusted WSS server. Does not translate/record a carrier call or promise a hosted endpoint. |
| Calls | Reply drafts & call companion | `flagship_auto_reply`; generated/predefined reply drafts and deliberate UI/TTS companion. No automatic replies, audio interception, or call digest from PCM. |
| Voice | Voice assistant | Visible ShortcutDispatcher route; active mic monitoring has its own foreground notification and Stop; optional screen text is local only, no visual streaming. Test Honor separately. |
| Voice | Voice recorder | `voice_memo`; mic recording UI; transcription/model summary separate. Phone microphone/storage/quality pending. |
| Voice | Read text aloud | `audio_reader`; TTS depends on installed voices and input. |
| Screen & search | Circle to Search | `circle_to_search`; fresh permitted screenshot and draw-first UI, supported Google/Bing or browser app handoffs; AI separated. |
| Screen & search | Web search & summary | `flagship_web_search`; web results need network; configured model for AI synthesis; verify provider/network, not inferred from route. |
| Screen & search | Entity extraction | `flagship_magic_portal`; user text to links/numbers/dates; explicit downstream actions. |
| Actions | Floating assistant button | `floating_assistant_popup`; existing stop/start toggle or overlay settings. Unlike the voice session, the shortcut itself does not listen. |
| Actions | Device actions | `flagship_os_agent_console`; Tool Studio/Feature Lab route. Model/permissions by action, sensitive confirmation, emergency stop. ODM restrictions still apply. |
| Actions | Assistant shortcuts | `assistant_shortcuts`; default assistant/available input mechanisms; depends on system/OEM. |
| Actions | Home widgets | `widgets_gallery`; Launcher pin support/refresh need device validation. |
| Actions | Routines & tasks | `macro_routines`; steps via existing router; unsupported actions excluded or fail safely; no implied unrestricted background scheduling. |
| Actions | Notification digest | `flagship_smart_notifications`; needs notification listener access and appropriate model for synthesis. |
| Writing & study | Notes & writing | `flagship_smart_notes`, legacy `flagship_writing_assistant` converge on SmartNotesScreen. Local edit, AI transformation conditioned on model setup. |
| Writing & study | Flashcards & quizzes | `study_flashcards`; study source and available model path determine generation. |

Device acceptance: expand each group, search Arabic and English for each capability, open and return from all routes, test existing deep links, and check permission denial/model missing/unsupported playback outcomes independently. Do not classify a routed/gated feature as physically tested from the JVM suite.
