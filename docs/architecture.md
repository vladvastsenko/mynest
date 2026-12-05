# Stage 2 / foundation
- Kotlin/Compose, Cozy Home, min API 26, target 36; single app Gradle module, package boundaries core/data/security/UI. Later extract feature modules.
- Encrypted Room database: only Household is implemented in schema 1. No destructive migration. SQLCipher compatibility and device/16KB tests remain mandatory. No unencrypted fallback. Keystore-wrapped random database key; does not yet implement PIN or biometric gating.
- DataStore holds non-sensitive presentation/regional settings. AppCompat stores selected language locally.
- Assets, vehicles, documents, stock, purchase lines, expenses, maintenance, reminders and their foreign keys are stage 3 onward; no fake data or simulated functional editors. Search currently filters module labels only.
- Future document storage: single encrypted attachment with explicit links. Purchase ledger: single financial source, split by currency. Stock: batches and movements. UUID identifiers for future domain entities. Default household singleton reserved.
- No network, accounts, ads, analytics, billing or automatic cloud backup. Explicit user encrypted backup and recovery not implemented yet; prevent release until tested.
- OCR, PDF, notifications, signing pipeline, adaptive list-detail layouts for real editors and native-language review remain open. Dashboard order/visibility is persisted in DataStore; settings remain accessible; narrow layout uses bottom navigation and windows >=600dp use a navigation rail.
- CI: resource parity and JVM tests only, no APK/AAB assembly. Official Gradle 8.13 wrapper, distribution checksum and JAR checksum checked in. CI audits merged app manifest, exported schema, test reports and ARM64 ELF alignment without APK/AAB assembly.

## Database audit
- Room 2.8.4 with SQLCipher Android 4.21.0 and explicit androidx.sqlite 2.7.0 (matches upstream POM). The upstream issue #81 was closed on 2026-08-18 after SQLCipher 4.18.0 added beginTransactionReadOnly support; minSdk here is 26. Source/API review and successful compile are not device validation.
- Wrapped key uses AtomicFile recovery; no new key is created when database or sidecar files exist. The app shows a localized error instead of deleting/resetting a database when initialization fails. No destructive migration fallback.
- Device-only test uses a unique temporary database, writes and reads through Room, checks cipher_version and encrypted header, rejects wrong key and reopens with the correct key. Instrumented tests have not run: APK assembly is not authorized.
- Before real data: commit generated Room schema v1, run instrumented tests on API 26 and 36 (including 16KB), test Keystore loss/tampering, migration, backup/restore, and package alignment. AAR ELF alignment is a partial check, not proof of final APK alignment.
- References: https://github.com/sqlcipher/sqlcipher-android/issues/81 ; https://central.sonatype.com/artifact/net.zetetic/sqlcipher-android/4.21.0 ; https://gradle.org/release-checksums/
