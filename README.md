# MyNest

Your home. Your life. Your data.

Android household organizer, version 0.7.2 under development. Inventory, warranties, shared document archive, scanner, calendar, transport household stock, shopping, home care, finance, medicine cabinet, utilities, pets, and security/backups implemented in source; device validation pending.

Cozy Home, home-heart icon, minSdk 26, targetSdk 36, 25 languages. Household records and OCR stay local in SQLCipher, with Android Keystore and automatic Android backup disabled. No MyNest account or developer server.

Free requires validated internet and shows Google AdMob ads when consent permits. Premium removes ad requests and provides offline access with periodic Play subscription verification. Intended price EUR 2.99/month, eligible 7-day trial; actual terms from Play Console. See [monetization configuration](docs/monetization.md) and [Play release gates](docs/play-readiness.md). Debug uses official test ads; release requires real MyNest IDs and the public licensing key.

CI: resource, JVM, migration, duplicate-class, merged-manifest and native alignment checks. Gradle 8.13, JDK 17. APK/AAB builds require explicit instruction. User data and signing secrets must never be committed.

Security: optional strong biometric app lock with Android screen-lock fallback, portable password-encrypted .mynest backup of all modules and settings, transactional restore and local data reset. No biometric templates or purchase credentials are exported. See docs/architecture.md and docs/play-readiness.md for limitations and release gates.

Size optimization: four OCR languages (RU/EN/DE/FR) bundled; 21 additional pinned language models downloaded only on explicit request and available offline thereafter. R8/resource shrink in release and opt-in optimized debug. ABI-specific test APKs.

User guide (Russian): [Phone and smartwatch notifications](docs/user-guide-ru.md).
