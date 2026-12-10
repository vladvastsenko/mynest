# MyNest

Your home. Your life. Your data.

Android household organizer, version 0.4.0 under development. Inventory, warranties, shared document archive, scanner, calendar, transport and household stock implemented in source; further modules and device validation pending.

Cozy Home, home-heart icon, minSdk 26, targetSdk 36, 25 languages. Household records and OCR stay local in SQLCipher, with Android Keystore and automatic Android backup disabled. No MyNest account or developer server.

Free requires validated internet and shows Google AdMob ads when consent permits. Premium removes ad requests and provides offline access with periodic Play subscription verification. Intended price EUR 2.99/month, eligible 7-day trial; actual terms from Play Console. See [monetization configuration](docs/monetization.md) and [Play release gates](docs/play-readiness.md). Debug uses official test ads; release requires real MyNest IDs and the public licensing key.

CI: resource, JVM, migration, duplicate-class, merged-manifest and native alignment checks. Gradle 8.13, JDK 17. APK/AAB builds require explicit instruction. User data and signing secrets must never be committed.
