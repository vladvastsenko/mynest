# MyNest Google Play reviewer workspace

## Before creating a candidate for Google Play

- Provision a **new, random alphanumeric code of at least 24 characters** (for example 36 lowercase hex characters from a secure random generator). Keep the plaintext only in the publishing team's private credential store and Google Play's App access declaration. Give Google the same reusable code regardless of region; do not use a trial, expiry, Play account, billing receipt, or customer data.
- Pass only the lowercase SHA-256 digest (no whitespace) using the `MYNEST_REVIEW_CODE_SHA256` GitHub Actions secret or the equivalent Gradle property. The release workflow passes the digest, never the cleartext code. With no digest, the review entry is not shown. The debug test fixture is not a production code, and release preflight rejects its digest.
- The verifier in the APK is not authentication for personal data or paid entitlements: it opens only a temporary workspace. Never reuse this code for anything else. Rotate the dedicated code and keep the App access declaration in sync with the actual Play build.
- The About entry replaces the Premium screen entry starting with 0.7.12 (43). Use the matching navigation instructions for the exact build submitted. Confirm the review code against the exact Play-installed build on a clean device, online and offline, before completing App access. No store submission is included here.

## App access text (English)

Open MyNest. Confirm the initial language if prompted. Go to **Settings → About the app → Google Play review mode**. If the free-plan offline screen blocks Settings, scroll to **About the app** near the bottom of that screen, then tap **Google Play review mode**. Enter the reusable code in this App access entry and tap **Continue**. This opens a separate sample household. You do not need a MyNest account, payment, trial, or personal documents. Use **Exit review mode** to return to the ordinary app; temporary app data is discarded when the workspace closes. Files explicitly exported with Android's file picker remain in the selected destination. The code can be used again.

- **Stock:** open the sample product to see the actual depletion forecast.
- **Shopping:** open Smart suggestions for purchasing suggestions and the suggested weekly basket.
- **Expenses:** inspect the monthly forecast and budget planning, or try the PDF, CSV and spreadsheet export options. **Income** shows the income statistics.
- **Inventory** and **Vehicles:** open the sample records and use Premium report exports. **Documents** contains a generated sample receipt for bundled on-device OCR; **Scan** offers the normal scanner. Optional network OCR-model downloads are intentionally not offered inside this temporary workspace.
- **Households** lets you add and switch isolated sample households. **Premium themes** applies the actual app theme colors without writing to personal settings.
- **Security and backups:** type a temporary sample password and create an encrypted sample backup, then type the same password to restore it. This uses the same backup codec and restore path as the ordinary app. For a real scheduled sample, optionally choose an empty temporary folder via the Android file picker, re-enter a temporary password, choose Daily or Weekly, and tap Save. Tap Run backup now to run an actual isolated Android WorkManager request without waiting for the interval. Then re-enter that password and tap Restore. Stop scheduled backups cancels the demo requests. Without a folder, the sample stays in memory. An explicitly selected folder receives a newly named encrypted sample, which is not removed after a successful export. The session stops on exit, household switch or process loss. The picker grant is temporary; the app neither takes nor releases persisted folder permissions in review mode. Regular billing, device security settings, saved purchase access and reminders are not exposed in the demo. Do not select or type personal information.

**Release gate:** This workspace validates real scheduler enqueue, execution and backup restore using isolated data. It exercises the system folder picker and writes a real verified sample when a destination is selected, but does not persist the grant or demonstrate process-restart operation. Do not declare complete access if those restricted production behaviors remain untestable.

Google's current requirements: https://support.google.com/googleplay/android-developer/answer/15748846?hl=en
