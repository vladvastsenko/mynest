# MyNest — Google Play release gate (2026-12-10)

Official rules: https://support.google.com/googleplay/android-developer/answer/11926878 ; https://developer.android.com/guide/practices/page-sizes ; https://support.google.com/googleplay/android-developer/answer/10144311 ; https://support.google.com/googleplay/android-developer/answer/10787469 ; https://support.google.com/googleplay/android-developer/answer/9859455

## Continuous checks
- API 36, min API 26; Java 17 and current AGP configuration.
- Internet/network state and Play Billing are needed for ads and entitlement verification. AD_ID is explicitly removed; audit other ad SDK permissions, no broad media/storage, location, exact alarm or account permissions. SAF and Share import; camera and notifications requested as needed.
- Audit release runtime dependency ELF segments for both 64-bit ABIs. This does not verify packaged AAB ZIP alignment.
- Local SQLCipher, Android Keystore and automatic backup disabled; Free uses AdMob + UMP; Premium uses Play Billing, no Firebase or MyNest account.
- Before release: re-check current policy, all SDKs and notices; run release lint and device tests incl. Android 16, 16 KB, foldable, font scaling, offline first launch, permissions and notification denial, SQLCipher upgrade, backup/restore, delete all.
- Signed AAB with Play App Signing, bundletool validation/16 KB ZIP alignment and Play pre-launch report. No APK/AAB until specifically authorized.
- Store listing, screenshots, icon, feature graphic, content rating, intended audience, ads declaration (yes), app access (no credentials), Data Safety review (Google Ads SDK data collection/sharing and Billing, not household document contents), export controls and applicable trader requirements.
- Privacy policy: draft in docs/privacy.html; publish on a verified public HTTPS page and link in app/store before release. No account-deletion URL required while no accounts exist. Full local deletion and encrypted backup are outstanding features. Reassess after any design change.
- No Play submission or approval claimed; owner must confirm final listing and declarations.

## Monetization changes
See [monetization.md](monetization.md). Review Google's SDK disclosure at https://developers.google.com/admob/android/privacy/play-data-disclosure ; IP address (may infer approximate location), device/app identifiers, product interactions, diagnostics and advertising data may be collected/shared by SDK depending on configuration. Verify exact final Data Safety answers and audience classification, consent messages, EEA/UK/Swiss requirements, and recurring subscription terms. Never declare no collection merely because household data stays local. Release test IDs and absent Play licensing public key are blocked by Gradle. Public policy URL still pending.

AdMob's transitive WorkManager may introduce generic foreground-service permission and service. MyNest does not run foreground services; the unused permission and SystemForegroundService are explicitly removed and the merged manifest audited. Only explicitly named permission-protected JobService/diagnostic components may be exported. Test ads and actual SDK behavior on device before release. Both legacy Google Advertising ID and AdServices AD_ID permissions removed.

## Security release checks
Optional Strong biometric unlock with device screen-lock fallback, manual password-encrypted backups, restore and app-data deletion are implemented in source. Confirm biometric enrollment changes, device credential fallback, cancellation and protection toggle, lock after background and screen off, Android 8/16 compatibility, complete restore after uninstall, corrupted/truncated/reordered backup and insufficient storage, document hashes, settings journal recovery, reminder restoration, and Android reset on actual devices. Run the added BackupDeviceTest only when test APK assembly is authorized. Device authentication is handled by Android; MyNest does not store a separate PIN; user-selected encrypted files may be saved by external file providers. Recheck final public privacy policy and Data Safety disclosures; no new account or server.
