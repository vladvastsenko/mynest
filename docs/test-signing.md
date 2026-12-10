# MyNest permanent Android test signature

This is a dedicated MyNest test identity. It is not a Tarkastus key, Google Play
app-signing key, or Play upload key. The APK stays a debug/test build using test ads.

1. In GitHub, create the Actions environment `mynest-test-signing` in
   [MyNest repository settings](https://github.com/vladvastsenko/mynest/settings/environments).
   Limit deployment branches to `main` only. Add required reviewers if available.
2. On your trusted computer, authenticate GitHub CLI as the owner. From the
   repository run `bash scripts/setup-test-signing.sh /absolute/private/path/MyNest-test.p12`
   with an existing private parent directory outside the repository. The command
   preserves a matching existing identity, creates a new key only if none is pinned,
   and never starts a build. Keep the keystore backed up and retain the password
   separately in your password manager. Neither belongs in git, issue comments, chat,
   shared folders, or build artifacts.
3. After merge, when a test APK is requested, run **MyNest signed ARM64 test APK**
   manually from `main`. Only distribute the `MyNest-ARM64-permanent-test-signature`
   artifact. The signing job verifies the exact pinned public certificate, package,
   ARM64 ABI and alignment before making that artifact available.

An old debug APK with a different signature cannot be updated in place. Do not
remove an installation containing real data until its external encrypted
`.mynest` backup has been trial-restored. Once installed, future test builds using
the same certificate can update in place (with compatible version codes).
