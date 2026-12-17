# Google Play candidate — MyNest 0.7.6 (37)

This candidate is based on the user-tested 0.7.5 (36) tree, d07021b. The package stays fi.vladi.mynest and the target remains API 36 (minimum 26). This release branch does not upload to Google Play.

## Workflow states

- Preflight runs debug JVM tests, migration/schema checks, resources, duplicate classes, merged manifest and dependency ELF alignment. It explicitly checks that release Gradle rejects the Google demo ad ID. This is not a production bundle build.
- The separate configuration check lists missing names only. If any input is missing, the bundle job is skipped; a successful preflight alone does not mean release is ready.
- If all production configuration is present, CI builds the minified release with R8 and resource shrinking, runs lint and release tests, runs bundletool validation, checks the actual app manifest and native library alignment, signs with the approved upload certificate, and provides an AAB digest. A release-only AAB never includes a debug ABI switch or debug Premium mode.
- Read or run the workflow on this exact branch. A retry or new push uses the configured repository secrets. Do not copy passwords, the raw keystore, or license values into issues, logs, or chat.

## Owner-side prerequisites

- Register the MyNest app in Play Console with package fi.vladi.mynest. Obtain its Google Play licensing RSA public key. Configure MyNest’s own AdMob app and distinct banner/interstitial units belonging to its publisher; configure UMP consent messages and verify app-ads.txt publisher association.
- Add the four values to the GitHub secrets named in the workflow. The four existing keystore secrets are reused only if that certificate is confirmed as the authorized Play upload certificate. Set MYNEST_PLAY_UPLOAD_SIGNER_SHA256 as an Actions repository variable to the independently verified upload fingerprint. If Play designates a different key, provision it securely and match the fingerprint before building. App signing and upload certificates can differ; a Play-signed installation may not update a QA APK signed by another key.
- Publish final privacy policy (not the marketing site's summary) on public HTTPS, linked from the Play listing and inside the app. Identify Vladi MTV and a verified privacy contact; confirm data handling, retention/deletion, user exports, Google ads/consent/Billing and optional OCR downloads. MyNest has no user account, so local data deletion and exported copies must not be confused with account deletion.
- Complete app access, Data safety, contains ads, audience/content rating, app category and applicable trader declarations. Technical Google SDK data is not the same as encrypted household records; do not declare that no data is collected merely because household records are local.
- Configure subscription mynest_premium, monthly base plan, prices and eligible trial; then exercise actual purchase/restore, UMP denial and no-fill, refund/expiry, online Free and offline Premium, locale switches, SQLCipher upgrade, backup/integrity/restore/delete and notification permission on the internal track. Run Play pre-launch results including a 16 KB device. No Google Play submission is implied by a green build.
