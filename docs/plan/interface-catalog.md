# Interface, localization and catalog

## Current State & Verified Issues

- MainActivity opens Chat on normal launch and uses five stable IDs: 0 Chat (`المحادثة`), 1 Assistant (`المساعد`), 2 Files (`ملفاتي`), 3 Tools (`الأدوات`), 4 System (`النظام`). Widgets target these IDs. Back closes embedded UI first and returns from other main tabs to Chat. Chat/Files drafts and Tools search/category/favorites/scroll state survive tab switches.
- The catalog currently splits 51 entries into 18 Assistant capabilities and 33 standalone Tools. Bilingual search matches all normalized terms across text, keywords and identifiers. Favorites, recents, filtered counts and empty-state recovery are exposed. `photos compress` is the regression example. Tool Studio and the Agent console are destinations within the app.
- System provides optional Permissions & Consent, readiness and engine settings. HomeCenter checks permission/role status on resume. Startup has no mandatory onboarding wall or blocking cloud disclosure. Engine controls carry cache settings. Chat starters prefill drafts.
- Five persistent themes are Aurora, Daylight, Cyber, Ocean and Emerald. Old `violet` maps to Cyber. Aurora caches size-dependent gradient brushes via `drawWithCache` and respects disabled motion. Arabic RTL and English LTR react to app locale, including Android 13+ per-app settings and a persisted fallback on API 29–32. Main navigation is localized. Some older tool surfaces still mix languages.
- Shared ToolTopBar uses mirrored Back. Bidi fixes cover Chat/Files writing direction, numeric units/diff counters and connected Arabic RSVP text. A source scan found no old country-flag/dice/joker glyphs or hardcoded arrow Back text.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/MainActivity.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/HomeCenterScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/SystemSettingsHubScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/OnboardingScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/UnifiedToolsScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/ChatScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/FilesQaScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/components/EmbeddedToolHost.kt`
- `app/src/main/java/com/privagpt/mobile/ui/components/ToolTopBar.kt`
- `app/src/main/java/com/privagpt/mobile/ui/theme/Theme.kt`
- `app/src/main/java/com/privagpt/mobile/ui/theme/Aurora.kt`
- `app/src/main/java/com/privagpt/mobile/ui/theme/AppLocale.kt`
- `app/src/main/java/com/privagpt/mobile/ui/theme/LocalizedLabels.kt`
- `app/src/main/java/com/privagpt/mobile/features/superhub/UnifiedToolCatalog.kt`
- `app/src/main/java/com/privagpt/mobile/features/superhub/SuperToolsHubScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/superhub/SuperToolActivity.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/WidgetsGalleryScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/PrivaSearchBarWidgetProvider.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/PrivaQuickNoteWidgetProvider.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/PrivaCommandDeckWidgetProvider.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/PrivaDailyBriefWidgetProvider.kt`
- `app/src/main/java/com/privagpt/mobile/features/widgets/PrivaSystemPulseWidgetProvider.kt`
- `app/src/main/java/com/privagpt/mobile/features/speedreader/SpeedReaderScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/worldclock/WorldClockScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/sensors/SensorToolboxScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/prayerhijri/PrayerHijriScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/docdiff/DocDiffCleanerScreen.kt`
- `app/src/main/res/values/assistant.xml`
- `app/src/main/res/values-ar/assistant.xml`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values-ar/strings.xml`
- `app/src/main/res/xml/interface_locales.xml`
- `app/src/test/java/com/privagpt/mobile/features/superhub/CatalogSplitAndLocalizationTest.kt`
- `app/src/test/java/com/privagpt/mobile/features/superhub/UnifiedToolCatalogTest.kt`

## Execution Checklist

- [x] Chat-first navigation, bilingual catalog split, theme and locale state, and tab restoration are implemented.
- [ ] [Fast] Walk Arabic/English settings, Tools search, Back, external settings return, rotation, widget destinations and restored Aurora selection. Check bidi punctuation/units and long labels.
- [ ] [Heavy] Complete remaining localized strings, TalkBack and empty-state copy where missing. Run the core journey at standard and 200% font size with keyboard open, and verify that primary actions are reachable.
- [ ] [Fast] Record long-reply frame timings with Aurora enabled on the demo phone. Check static fallback when animations are disabled.

## Handoff Notes

Start with `photos compress`, Files → Tools restoration, Android Back, a missing conversation title and Aurora relaunch in both locales. Historic appearance and Arabic source-picker screenshots are under [evidence](../evidence/). Add translations to both locale variants for every edited surface.
