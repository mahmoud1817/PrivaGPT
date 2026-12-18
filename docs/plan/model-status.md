# Shared model status (staged)

A compact model strip above the main tabs shows the selected general assistant model and its current readiness. The same status routes directly to AI Engine without losing the originating tab. A local GGUF can remain selected after idle eviction or RAM pressure: distinguish the selected path from the runtime's loaded path; **Load** warms the selected model only when the foreground Chat/Agent is not busy. Loading is not required before every turn because the local engine can still load on demand. No mode fallback or additional download is initiated by the strip. Cloud shows configured, not "connected" (a live connection test is a separate action). Hybrid identifies the route and can use either configured component. Feature-specific assignments may override the general model and should be shown in the feature (including separate speech and translation roles in Live Subtitles).

Device validation: local selection versus unload, reloading from each tab, missing model/key, changing engine and returning to the same tab, special cases for Hybrid, and readably truncated names with large text. No APK before owner approval.

### LiteRT-LM text phase

The local list badges show GGUF or LiteRT-LM. The same selected-vs-loaded
status, load/unload, cache reset and idle eviction apply to either runtime.
A LiteRT load is shown as CPU, not inferred from a phone's NPU specification.
Only app-main-process text inference is allowed; the assistant process hands
off to the main app. Physical-device verification is pending.
