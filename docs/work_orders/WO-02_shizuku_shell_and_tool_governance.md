# WO-02 — Shizuku Shell Safety, Preview Identity & Tool Governance

## 1. Goal & Risk Summary
Eliminate the `PrivaUserService.execSync()` >64 KiB pipe deadlock, fix hardcoded `OWN_PACKAGE` breaking `PROJECT_MEDIA` AppOps and sibling cleanup on Preview builds (`com.privagpt.mobile.preview`), close `ShellSanitizer` `uid=2000` quote-breakout / metacharacter / URI-scheme injections, stop Shizuku `dumpUiXml()` banking-app leaks and `/data/local/tmp/privagpt_ui_dump.xml` persistence, enforce `SHELL_TEMPLATE` + `INTENT_URI` approval gates across Chat and Orchestrator, block `run_shell` and diagnostic cloud calls under Local-only / `LOCAL_GGUF` modes, and pause all tool auto-execution when `PromptInjectionGuard` triggers.
**Primary Risk:** Breaking legitimate Shizuku shell helpers (`RamBoostManager`, `uiautomator dump`, `appops set`) by over-restricting internal commands vs. custom `SHELL_TEMPLATE` arguments. Keep `ShellSanitizer` strict on user/LLM templated commands while fixing `execSync()` pipe draining cleanly for all internal and custom shell calls.

---

## 2. Exact Files to Modify
1. `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt` (`L42–L55`, `L256–L366` — `cleanupStaleSiblings`, `grantSelfAppOps`, `dumpUiXml`, `captureScreenToFile`, `runShellCommand`, `isDangerousCommand`, `execSync`, `companion object`)
2. `app/src/main/java/com/privagpt/mobile/domain/tools/ShellSanitizer.kt` (`L11–L81` — `DANGEROUS_ARG_CHARS`, `validateTemplate`, `renderSafeCommand`, `renderSafeUri`)
3. `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt` (`L62–L82`, `L197–L225`, `L331–L408` — `serviceConnection.onServiceConnected`, `captureFreshUiSnapshot`, `executeBuiltInTool` `"tap_text"` & `"input_text"`)
4. `app/src/main/java/com/privagpt/mobile/core/privacy/ToolPrivacyBoundary.kt` (`L7–L13` — `toolRequiresExternalHandoff`)
5. `app/src/main/java/com/privagpt/mobile/core/perception/PromptInjectionGuard.kt` (`L48–L60`, `L95–L107` — `wrapUntrustedScreen`, `SENSITIVE_TOOLS`)
6. `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt` (`L225–L246`, `L520–L535`, `L570–L578`, `L1045–L1058` — `runPrompt`, `runAutonomousAgent` confirmation/injection gate & `CancellationException` audit, `logAudit`)
7. `app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt` (`L882–L903`, `L942–L968`, `L1319–L1327` — `runPrompt` `expectedCloudModel` pin, `needsConfirm` tool gate, `prepareRetry` pin)
8. `app/src/main/java/com/privagpt/mobile/features/agent/AgentController.kt` (`L293–L360` — `runSelfDiagnostics`)
9. `app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt` (`L205–L215` — `AuditDao`)

---

## 3. Do-Not-Touch Guardrails
- **Do NOT** change `app/src/main/aidl/com/privagpt/mobile/shizuku/IPrivaUserService.aidl` method signatures (keeps Binder interface binary-compatible).
- **Do NOT** change `ShizukuExecutor.runPrivilegedShell()`'s `Result.success("EXIT($code): ...")` return contract (`RamBoostManager` parses stdout lines from non-zero shell runs).
- **Do NOT** edit `ActionIntentClassifier.kt`, `CommandTriggerRegistry.kt`, `InstalledAppRegistry.kt`, or `ToolRegistryRepository.kt`.
- **Do NOT** touch `RAG_FTS_RANK` or `RagDao` in `PrivaDao.kt` in this WO (reserved for **WO-03**; restrict `PrivaDao.kt` edits strictly to `interface AuditDao` at `L205–L215`).

---

## 4. Surgical Specification per Fix

### Fix 2.1 — `PrivaUserService`: Concurrent Pipe Drain, Dynamic `BuildConfig.APPLICATION_ID`, Temp Cleanup & Path Confinement (`P2-P0-1`, `P2-P0-2`, `P2-P0-3`, `P2-P1-8`)
- **Before:**
  - `execSync()` calls `process.waitFor(timeoutMs)` *before* reading `process.inputStream`, deadlocking any command (`dumpsys`, `pm list`, large `uiautomator` XML) emitting >64 KiB until timeout kill.
  - `OWN_PACKAGE = "com.privagpt.mobile"` rejects `grantSelfAppOps("com.privagpt.mobile.preview")`, misses Preview sibling PIDs in `cleanupStaleSiblings()`, and omits PrivaGPT from `PROTECTED_PREFIXES`.
  - `dumpUiXml()` leaves unredacted `/data/local/tmp/privagpt_ui_dump.xml` on disk permanently.
  - `captureScreenToFile()` overwrites any absolute `/` path as `uid=2000`, and `isDangerousCommand()` is bypassed by repeated spaces (`pm  disable`), `cmd package uninstall`, or flag permutations (`rm -r -f /data`).
- **After:**
  1. Replace `private const val OWN_PACKAGE = "com.privagpt.mobile"` with `private val OWN_PACKAGE = com.privagpt.mobile.BuildConfig.APPLICATION_ID`, use `"pidof $OWN_PACKAGE:privagpt_user_service"` in `cleanupStaleSiblings()`, and include `OWN_PACKAGE` + `"com.privagpt.mobile"` in `PROTECTED_PREFIXES`.
  2. In `dumpUiXml()`, wrap the dump + read in `try { ... } finally { runCatching { File(outPath).delete() }; execSync("rm -f /data/local/tmp/privagpt_ui_dump.xml", 1500) }`.
  3. In `captureScreenToFile(outputPath)`, canonicalize `File(target).canonicalPath` and require that it starts with `"/data/local/tmp/privagpt_"` (or `"/sdcard/Android/data/$OWN_PACKAGE/cache/"` / `"/storage/emulated/0/Android/data/$OWN_PACKAGE/cache/"`) and ends with `".png"` or `".jpg"` with no `".."` segments; otherwise return `"ERROR: invalid path"`.
  4. Harden `isDangerousCommand(cmd)` by collapsing whitespace (`cmd.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()`) and blocking `cmd package uninstall`, `cmd package disable`, `cmd package clear`, `pm clear`, `dd if=`, `mkfs`, `mount `, and `rm ` targeting `/`, `/data`, `/system`, `/sdcard`, or `/storage` regardless of flag ordering (`-rf`, `-fr`, `-r -f`).
  5. Drain `process.inputStream` concurrently with `waitFor()` using a bounded reader thread (cap at `512 * 1024` chars so runaway output cannot OOM the `:privagpt_user_service` heap):
  ```kotlin
  private fun execSync(command: String, timeoutMs: Int): Pair<Int, String> = runCatching {
      val process = ProcessBuilder("sh", "-c", command)
          .redirectErrorStream(true)
          .start()
      runCatching { process.outputStream.close() }
      val buffer = StringBuilder()
      val reader = Thread({
          runCatching {
              process.inputStream.bufferedReader().use { br ->
                  val chunk = CharArray(4096)
                  while (true) {
                      val n = br.read(chunk)
                      if (n < 0) break
                      if (buffer.length < MAX_STDOUT_CHARS) {
                          buffer.append(chunk, 0, minOf(n, MAX_STDOUT_CHARS - buffer.length))
                      }
                  }
              }
          }
      }, "PrivaShellDrain").apply { isDaemon = true; start() }

      val finished = process.waitFor(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
      if (!finished) {
          process.destroyForcibly()
          reader.join(300)
          return -1 to "Command timed out after ${timeoutMs}ms"
      }
      reader.join(1000)
      process.exitValue() to buffer.toString().trim()
  }.getOrElse { err -> -1 to (err.message ?: "Execution failure") }
  ```

### Fix 2.2 — `ShellSanitizer`: Quote-Context Rejection, Extended Metacharacters, Post-Substitution Validation & URI Scheme Allowlist (`P2-P0-1`, `P2-P1-5`)
- **Before:** `ShellSanitizer` allows `&`, `<`, `>`, and NUL in args; wraps `{{arg}}` in `'...'` even when the template already wrote `'{{arg}}'` (causing single-quote breakout `& id #`); validates only pre-substitution templates; and allows `file://`, `content://`, `intent://`, `javascript:` in `renderSafeUri()`.
- **After (`ShellSanitizer.kt`):**
  1. Expand `DANGEROUS_ARG_CHARS` to include `"&"`, `"<"`, `">"`, `"\u0000"`, `"\$"` (in addition to `";"`, `"&&"`, `"||"`, `"|"`, ``"`"``, `"\$("`, `"\n"`, `"\r"`).
  2. In `validateTemplate(template)`:
     - Reject unclosed quotes or any `{{placeholder}}` directly adjacent to or enclosed inside single/double quotes (e.g. scan quote state across `template` before each `PLACEHOLDER_REGEX` match: if currently inside `'...'` or `"..."`, fail with `"Do not wrap {{placeholder}} in quotes; ShellSanitizer quotes arguments automatically"`).
     - Normalize whitespace (`replace(Regex("\\s+"), " ")`) and check expanded protected patterns (`com.hihonor.`, `com.huawei.`, `pm uninstall`, `pm disable`, `pm clear`, `cmd package uninstall`, `cmd package disable`, `rm -rf /`, `rm -r`, `reboot`, `svc power shutdown`).
  3. In `renderSafeCommand(template, args)`: after substituting `posixSingleQuote(value)`, run the normalized safety guardrail check **again on `rendered`** before returning `Result.success(rendered)`.
  4. Add `validateUriTemplate(template: String): Result<Unit>` and enforce in `renderSafeUri(template, args)`: parse scheme of trimmed `rendered` URI (`rendered.substringBefore(':').lowercase(Locale.ROOT)`) and allow **only** `setOf("https", "http", "mailto", "geo", "tel")`; reject `intent:`, `file:`, `content:`, `javascript:`, `data:`, or scheme-less URIs with `Result.failure(IllegalArgumentException(...))`.

### Fix 2.3 — `ShizukuExecutor`: Off-Main Bind Probe, `blockedApp` Short-Circuit, Redacted `tap_text` & Sensitive Clipboard Paste (`P2-P0-3`, `P2-P1-3`, `P2-P1-8`)
- **`onServiceConnected` (`L63–L81`):** Assign `userService = stub` immediately, then launch `executorScope.launch(Dispatchers.IO)` (`CoroutineScope(SupervisorJob() + Dispatchers.IO)`, cancelled in `dispose()`) to execute `stub.uid`, `stub.grantSelfAppOps(BuildConfig.APPLICATION_ID)`, and `stub.pingLatencyUs()` off the Main thread before `_state.update`.
- **`captureFreshUiSnapshot` (`L202–L210`):** Change `if (fastSnap != null && fastSnap.nodes.isNotEmpty())` to:
  ```kotlin
  if (fastSnap != null && (fastSnap.blockedApp || fastSnap.nodes.isNotEmpty())) {
      return@withContext fastSnap
  }
  ```
  so blocked banking/authenticator screens return the empty `blockedApp = true` snapshot immediately and **never** fall through to `svc.dumpUiXml()`.
- **`executeBuiltInTool("tap_text")` (`L338–L367`):** Read `val redact = keyStore.redactSensitiveNodes` and `val customBlocked = keyStore.customBlockedPackages` (inject `keyStore: SecureKeyStore` into `ShizukuExecutor` if not already held, or read via `SecureKeyStore.readPrivacySettings(appContext)`!). *(Check constructor callers first: reading `val (redact, customBlocked) = SecureKeyStore.readPrivacySettings(appContext)` avoids changing `ShizukuExecutor`'s constructor signature across `AppContainer` and tests!)* Pass `redactSensitive = true` and `customBlockedPackages = customBlocked` to `UiAutomatorXmlParser.parse(...)`. If `snap.blockedApp`, immediately return `false to "Blocked: target screen is a protected app"` with zero `Visible:` labels.
- **`executeBuiltInTool("input_text")` (`L396–L405`):** First abort if `captureFreshUiSnapshot(excludeOwnApp = true)?.blockedApp == true`. On the `KEYCODE_PASTE` clipboard fallback, attach `PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }` to `ClipData.description.extras` and clear the primary clip (`cm.clearPrimaryClip()` on API 28+) 400ms after `svc.pressKey(KeyEvent.KEYCODE_PASTE)`.

### Fix 2.4 — Tool Governance, Injection Pause, Approval Gates, Local-Only Diagnostics & Bounded Redacted Audit (`P2-P0-4`, `P3-P0-3`, `P2-P1-2`, `P2-P1-5`, `P3-P1-2`, `P3-P1-8`)
1. **`ToolPrivacyBoundary.kt:L9–L11`:** Add `"run_shell"` to the `ToolKind.BUILTIN` external-handoff set:
   `setOf("browser_search", "youtube_search", "open_url", "whatsapp_message", "run_shell")`.
2. **`PromptInjectionGuard.kt`:**
   - At `L52–L54`, replace case-sensitive `.replace(...)` with `Regex("</?UNTRUSTED_SCREEN_CONTENT>", RegexOption.IGNORE_CASE)` replacement (`[UNTRUSTED_SCREEN_CONTENT]`).
   - Add `"browser_search"`, `"youtube_search"`, `"tap_text"`, `"tap_node"`, `"launch_app"` to `SENSITIVE_TOOLS`.
3. **`PrivaAgentOrchestrator.kt`:**
   - In `runPrompt()` (`L226–L245`): add optional parameter `expectedCloudModel: String? = null` (defaulting to `val resolvedExpectedModel = expectedCloudModel ?: keyStore.cloudModelForRole(modelRole, expectedCloudBaseUrl ?: keyStore.apiBaseUrl).ifBlank { keyStore.apiModel }.takeIf { expectedCloudBaseUrl != null }`) and forward `expectedCloudModel = resolvedExpectedModel` into `ProviderRequest`.
   - In `runAutonomousAgent()` (`L523–L532`): pause **all** tool auto-execution whenever `injectionScan.suspicious` is `true` (`val blockedByInjectionGuard = injectionScan.suspicious`), and force confirmation when `reg.kind == ToolKind.SHELL_TEMPLATE || reg.kind == ToolKind.INTENT_URI`.
   - At `L571–L577` (`catch (ce: CancellationException)`): wrap `logAudit(...)` in `withContext(NonCancellable)` before rethrowing `ce`.
   - In `logAudit(...)` (`L1045–L1058`): pass `detail` through `PrivacyRedactor.redactText(detail).first.orEmpty().take(260)` and call `auditDao.appendBounded(entry)` (`maxRows = 500`).
4. **`PrivaDao.kt` (`AuditDao`, `L205–L215`):** Add `@Query("DELETE FROM audit_logs WHERE id NOT IN (SELECT id FROM audit_logs ORDER BY ts DESC, id DESC LIMIT :keepCount)") suspend fun trimToLatest(keepCount: Int = 500)` and `@Transaction suspend fun appendBounded(log: AuditLogEntity, keepCount: Int = 500) { insert(log); trimToLatest(keepCount) }`.
5. **`ChatController.kt`:**
   - At `L946–L948`, update `needsConfirm` to include `reg.kind == ToolKind.SHELL_TEMPLATE || reg.kind == ToolKind.INTENT_URI`.
   - At `L882–L903` and `L1319–L1327` (`prepareRetry`), capture `val pinnedCloudModel = keyStore.apiModel.trim().takeIf { activeMode != PreferredAiMode.LOCAL_GGUF && it.isNotBlank() }` and pass `expectedCloudModel = pinnedCloudModel` to `orchestrator.runPrompt(...)`.
6. **`AgentController.kt` (`runSelfDiagnostics`, `L293–L360`):**
   - Synchronize under `runLock` / `activePromptJob` so `stopAgentRun()` cancels diagnostics cleanly.
   - Skip the live Cloud API stream probe completely (recording `"Cloud API: Skipped (Local Offline / Local-only mode active)"`) whenever `keyStore.activeAiMode == PreferredAiMode.LOCAL_GGUF || PrivacyFirewall.isBlocked()`, and wrap the cloud probe (when in Cloud/Hybrid mode) in `withTimeout(15_000L)` using `cloudProvider.testConnection(profile)` instead of raw `cloudClient.streamChat(...)`.

---

## 5. Required Regression Tests
1. **Update `app/src/test/java/com/privagpt/mobile/domain/tools/ShellSanitizerAndToolParserTest.kt`:**
   - `rejectsPreQuotedPlaceholderBreakoutAttempt()` — `renderSafeCommand("echo '{{msg}}'", mapOf("msg" to "x' & id #"))` MUST return `Result.failure`.
   - `rejectsBackgroundAmpersandAndRedirectionInArgs()` — `args` with `&`, `<`, `>`, `\u0000` MUST return `Result.failure`.
   - `blocksPostSubstitutionProtectedCommandConstruction()` — `renderSafeCommand("pm {{sub}} com.example", mapOf("sub" to "uninstall"))` MUST return `Result.failure`.
   - `renderSafeUriBlocksFileContentIntentAndJavascriptSchemes()` — `file:///data/...`, `content://...`, `intent://...`, `javascript:alert(1)` fail while `https://example.com?q={{q}}` succeeds.
2. **Update `app/src/test/java/com/privagpt/mobile/core/privacy/HandoffAndRedirectPolicyTest.kt`:**
   - `builtinRunShellRequiresExternalHandoffUnderLocalOnly()` — asserts `toolRequiresExternalHandoff("run_shell", ToolKind.BUILTIN) == true`.
3. **Update `app/src/test/java/com/privagpt/mobile/core/perception/PromptInjectionAndSafetyTest.kt`:**
   - `wrapUntrustedScreenEscapesMixedCaseClosingDelimiters()` — `"</untrusted_screen_content>"` and `"</Untrusted_Screen_Content>"` are defanged.
   - `sensitiveToolsIncludeExfiltrationAndClickTools()` — asserts `browser_search`, `tap_text`, `tap_node`, `launch_app` return `isSensitiveTool(...) == true`.
4. **Add `app/src/test/java/com/privagpt/mobile/shizuku/PrivaUserServiceAndApprovalGateTest.kt`:**
   - `execSyncDrainsLargeStdoutOver64KiBWithoutDeadlock()` — runs a >128 KiB stdout command against the concurrent pipe-drain helper and verifies completion well under timeout with bounded truncation.
   - `dangerousCommandDetectorCatchesExtraSpacesAndCmdPackageVariants()` — verifies `"pm   disable ..."`, `"cmd package uninstall ..."`, `"rm -r -f /data/..."` are blocked.
   - `chatAndOrchestratorAlwaysRequireApprovalForShellTemplateAndIntentUri()` — verifies `SHELL_TEMPLATE` and `INTENT_URI` tools with `requiresConfirmation = false` still compute `needsConfirm == true` even when `autoExecuteSafeTools == true`.

---

## 6. Verification Commands
Run in Windows PowerShell from `c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`:
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python docs/plan/checks/check_source_encoding.py
```

---

## 7. Changelog Entry Template
Append this exact 4-line block to `docs/work_orders/CHANGELOG_FINAL.md` upon completion:
```markdown
### WO-02 — Shizuku Shell Safety, Preview Identity & Tool Governance
- **Fixed:** Eliminated `PrivaUserService.execSync()` >64 KiB pipe deadlock via concurrent bounded stdout draining, switched `OWN_PACKAGE` to `BuildConfig.APPLICATION_ID` for Preview `PROJECT_MEDIA` AppOps & sibling cleanup, hardened `ShellSanitizer` against quoted-placeholder breakout / `&<>` metacharacters / post-substitution commands / unsafe URI schemes, stopped Shizuku `blockedApp` banking `dumpUiXml()` fallthrough and `/data/local/tmp/privagpt_ui_dump.xml` persistence, redacted `tap_text` & `audit_logs` (capped to 500 rows), enforced mandatory `SHELL_TEMPLATE`/`INTENT_URI` approval in Chat & Orchestrator, paused all auto-exec tools on `PromptInjectionGuard` hits, blocked `run_shell` in Local-only mode, and stopped `AgentController.runSelfDiagnostics()` cloud traffic in `LOCAL_GGUF` mode.
- **Tests:** Updated `ShellSanitizerAndToolParserTest`, `HandoffAndRedirectPolicyTest`, `PromptInjectionAndSafetyTest`, and added `PrivaUserServiceAndApprovalGateTest` (all green).
- **Device-Pending:** Physical Shizuku `PROJECT_MEDIA` auto-grant and `uiautomator dump` cleanup verification on Honor Win RT running `com.privagpt.mobile.preview`.
```
