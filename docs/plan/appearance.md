# Appearance and motion

Pending release. The System screen shows a full-width **Themes & appearance** entry with the active theme name. Five saved style IDs remain compatible: `emerald`, `daylight`, `ocean`, `cyber` (legacy `violet`), and `aurora`. The theme sheet previews chat colors in context, offers labeled radio selection, and applies changes immediately through existing private `appearance/theme` preferences. No theme choice is sent off-device.

The shared Material 3 scheme defines all surface levels for each palette and separate foreground roles. The navigation shell uses an opaque themed surface for predictable text contrast. Background decoration is static rather than a full-screen redraw loop. Tab changes animate one screen at a time for 180 ms at most (opacity and 5 dp travel), active icons spring without overshoot, and Aurora's empty-chat header settles once. Ongoing processing feedback is distinct from background decoration.

The optional **Reduce motion** switch persists under `appearance/reduce_motion`, and custom animations also check Android's animator setting. Standard Android and Material control feedback follow their own system-level motion preferences.

Design reference: [Android Compose Animation Quick Guide](https://developer.android.com/develop/ui/compose/animation/quick-guide) recommends moving visual-only frame work to the draw phase. Do not implement simultaneous old/new tab compositions: several tabs bind voice or device effects.

## Device acceptance checklist

- Open System → Themes & appearance from both Arabic and English layouts, including at large font size. Check current radio selection, view all options and the motion switch, try each theme, then reopen the app to verify persistence.
- Verify readability of active/inactive navigation, chat/secondary labels, dialogs, and settings in Daylight and the four dark palettes. Status/navigation bar icons should keep the correct light/dark polarity.
- Switch rapidly between tabs and back to chat: check that no duplicate speech/device actions occur and that scrolling or typing remains responsive. Repeat with the app's Reduce motion on, then with Android animations disabled; custom motion should stop in either case. Profile an actual device before claiming frame pacing.

Source-level contrast check: 15 opaque foreground/background pairs per palette (75 total) were checked using sRGB relative luminance. The weakest checked pairs were Daylight 4.76:1, Emerald 6.58:1, Aurora 7.27:1, Cyber 6.46:1, and Ocean 7.02:1. This does not establish contrast for every legacy hard-coded/transparent control or substitute for visual/device inspection. Both localized appearance resource XML files also parsed successfully.

### Phase 1 handoff
- Appearance uses an opaque scrim and skips the partially expanded state. The first row remains readable at narrow widths; the language options are full-width radio items. AI Engine modes wrap in place rather than clipping in an RTL horizontal strip.
- API 33+ gets selection from Android's own app language setting. API 29–32 uses an explicit private preference; «اتبع لغة النظام» clears the override. Home widgets bind the same effective language when refreshed. No global `Locale.setDefault`.
- The older `appearance-ar.png` was used to identify the issue, not as evidence that the updated build was run. See [phase 1 evidence](phase-1-build-widgets.md) for device acceptance.
