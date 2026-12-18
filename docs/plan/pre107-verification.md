# PrivaGPT: final source verification before Preview 1.0.7

11 December 2026 — source-only. No APK was assembled, signed, installed or published in this round. Private Preview **1.0.6 (versionCode 7 / ARM64)** remains the last delivered APK. Application IDs, tab order and the protected Android IME identity were not changed.

## Corrections
1. **Encoding and attachment identity.** The strict UTF-8 sweep did not find raw mojibake in this checkout, including FilesQaMode and the chat sources. The old emoji is no longer the data source for new attachments. Unreleased Room v4 adds `hasImageAttachment NOT NULL DEFAULT 0`; the 3→4 migration keeps original messages unchanged. Known clean and broken legacy paperclip variants are recognized by escaped compatibility constants only. Both user and assistant parts of an image turn stay out of automatic history; image retries require fresh attachment. The on-screen user-facing paperclip still displays.
2. **Opt-in Personal Memory Vault.** Off by default in Chat. The enabled Vault may supply at most six recent saved notes, capped at 1,200 UTF-16 units for the quoted data body. Plain text only, via the typed local provider. An eligible opted-in Hybrid request pins to Local and does not fall back to Cloud if unavailable. No facts are read or attached for an external provider, tools, images, screen, Files or web. Replies that may contain notes are marked before output and excluded from automatic context. A process-local HMAC checks the effective snapshot on retry without storing raw facts in the checkpoint; mismatch or lost fingerprint context keeps the original reply.
3. **Documentation.** README and the plan now refer to the current source and its release boundary. The 25-item audit separates source/host evidence, device acceptance, and public-only policy (including `QUERY_ALL_PACKAGES`). The verified clean source archive is separate from existing Drive build/cache folders, which were not deleted.
4. **Gradle.** The latest 8.14.x patch in the official checksum list was 8.14.9. The wrapper and the complete distribution match Gradle's published hashes:
   - Complete ZIP: `03b5f470430443797780e50294008d7fc61d4a289ae77ef22b1304751da12d14`
   - Wrapper JAR: `ad16bca46cb71bb5887c546860d93992aeee35c1fdaf4a242b0a612375d937e0`
   - [Gradle release checksums](https://gradle.org/release-checksums/#8.14.9), [security advisory GHSA-xwqc-3h47-hg64](https://github.com/gradle/gradle/security/advisories/GHSA-xwqc-3h47-hg64).

## Host verification — JDK 17.0.21.1, SDK 36, Gradle Wrapper 8.14.9
- `./gradlew --no-daemon -PprivaStandalone=true :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug`: **407/407 JVM tests** in 122 suites, zero skipped, **0 Lint errors / 123 warnings**.
- `./gradlew --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest`: **407/407 JVM tests** in 122 suites, zero skipped, optional OCR AAR digest gate passed.
- Strict UTF-8 scan: 283 Android main source files and 122 test/fixture files; no known raw mojibake signatures.
- SQLite check against the actual Room/KSP v4 export: migrations 1→4, 2→4, 3→4 preserve rows and enforce schema, defaults, foreign keys and cascade behavior.
- Server: clean locked npm install, seven signaling tests, and two-peer Chromium WebRTC/WSS loopback including audio, expiry and DTLS safety-number checks. No external service was deployed.
- All changed application/build/documentation files and individual digests: [SHA-256 manifest](pre107-changed-files.sha256).

**Device and packaging are separate gates.** No Honor hardware verification in this round. When the owner asks for a new Preview, run Release R8, native and archive 16 KiB alignment checks, plus APK/signer/package identity acceptance on the signed output. Host compilation is not physical validation.
