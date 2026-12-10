# MyNest — Google Play release gate (2026-12-10)

Official rules: https://support.google.com/googleplay/android-developer/answer/11926878 ; https://developer.android.com/guide/practices/page-sizes ; https://support.google.com/googleplay/android-developer/answer/10144311 ; https://support.google.com/googleplay/android-developer/answer/10787469 ; https://support.google.com/googleplay/android-developer/answer/9859455

## Continuous checks
- API 36, min API 26; Java 17 and current AGP configuration.
- No network, advertising ID, broad media/storage, location, exact alarm, or account permissions. SAF and Share import; camera and notifications requested as needed.
- Audit release runtime dependency ELF segments for both 64-bit ABIs. This does not verify packaged AAB ZIP alignment.
- Local SQLCipher, Android Keystore and backup disabled; no ads, billing, analytics, Firebase, account creation.
- Before release: re-check current policy, all SDKs and notices; run release lint and device tests incl. Android 16, 16 KB, foldable, font scaling, offline first launch, permissions and notification denial, SQLCipher upgrade, backup/restore, delete all.
- Signed AAB with Play App Signing, bundletool validation/16 KB ZIP alignment and Play pre-launch report. No APK/AAB until specifically authorized.
- Store listing, screenshots, icon, feature graphic, content rating, intended audience, ads declaration (no), app access (no credentials), Data Safety review (expected no collection/sharing if final build matches local-only design), export controls and applicable trader requirements.
- Privacy policy: draft in docs/privacy.html; publish on a verified public HTTPS page and link in app/store before release. No account-deletion URL required while no accounts exist. Full local deletion and encrypted backup are outstanding features. Reassess after any design change.
- No Play submission or approval claimed; owner must confirm final listing and declarations.
