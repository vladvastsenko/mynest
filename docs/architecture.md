# Stage 2 / foundation
- Kotlin/Compose, Cozy Home, min API 26, target 36; single app Gradle module, package boundaries core/data/security/UI. Later extract feature modules.
- Encrypted Room database: only Household is implemented in schema 1. No destructive migration. SQLCipher compatibility and device/16KB tests remain mandatory. No unencrypted fallback. Keystore-wrapped random database key; does not yet implement PIN or biometric gating.
- DataStore holds non-sensitive presentation/regional settings. AppCompat stores selected language locally.
- Assets, vehicles, documents, stock, purchase lines, expenses, maintenance, reminders and their foreign keys are stage 3 onward; no fake data or simulated functional editors. Search currently filters module labels only.
- Future document storage: single encrypted attachment with explicit links. Purchase ledger: single financial source, split by currency. Stock: batches and movements. UUID identifiers for future domain entities. Default household singleton reserved.
- No network, accounts, ads, analytics, billing or automatic cloud backup. Explicit user encrypted backup and recovery not implemented yet; prevent release until tested.
- OCR, PDF, notifications, signing pipeline, reorder/hide dashboard cards, adaptive list-detail layouts and full translation review remain open.
- CI: resource parity and JVM tests only, no APK/AAB assembly. Build tooling pinned by CI; Gradle wrapper not yet checked in.
