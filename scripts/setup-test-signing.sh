#!/usr/bin/env bash
# Run as the repository owner, on a trusted local computer. Never in CI.
set +x
set -euo pipefail
umask 077
repo=vladvastsenko/mynest
environment=mynest-test-signing
alias=mynest-test
key_name=MYNEST_TEST_KEYSTORE_B64
pass_name=MYNEST_TEST_KEYSTORE_PASSWORD
cert_name=MYNEST_TEST_CERT_SHA256
fail() { printf '%s\n' "$*" >&2; exit 1; }
if [[ $# != 1 || ! -t 0 || "${CI:-}" == true ]]; then
  fail "Usage: bash scripts/setup-test-signing.sh /private/backup/location/MyNest-test.p12"
fi
key=$1
[[ "$key" = /* && ! -L "$key" && -d "$(dirname -- "$key")" ]] || fail "Pass an absolute file path in an existing private directory."
for cmd in gh keytool openssl base64; do command -v "$cmd" >/dev/null || fail "Missing $cmd"; done
gh auth status --hostname github.com
gh api "repos/$repo/environments/$environment" --silent || fail "Create the protected environment first (see docs/test-signing.md)."
secrets="$(gh secret list --repo "$repo" --env "$environment" --json name --jq '.[].name')"
cert="$(gh variable list --repo "$repo" --env "$environment" --json name,value --jq '.[] | select(.name == "MYNEST_TEST_CERT_SHA256") | .value')"
has_secret() { grep -Fxq "$1" <<<"$secrets"; }
if [[ -z "$cert" ]] && { has_secret "$key_name" || has_secret "$pass_name"; }; then
  fail "Existing secrets without a certificate pin: refusing to replace the signing identity."
fi
if [[ -n "$cert" && ! -f "$key" ]]; then fail "A certificate is already pinned. Use its existing local keystore, not a new one."; fi
if [[ ! -e "$key" ]]; then
  work="$(mktemp -d "$(dirname -- "$key")/.mynest-key.XXXXXXXX")"
  trap 'rm -rf -- "$work"' EXIT
  printf '%s\n' "Choose a strong unique keystore password. Keep it in your password manager."
  keytool -genkeypair -storetype PKCS12 -keystore "$work/key.p12" -alias "$alias" \
    -keyalg RSA -keysize 3072 -validity 12000 -dname 'CN=MyNest Android Test Signing'
  ln -- "$work/key.p12" "$key"
fi
read -r -s -p 'MyNest keystore password: ' password
printf '\n'
export MYNEST_LOCAL_PASSWORD="$password"
actual="$(keytool -exportcert -storetype PKCS12 -keystore "$key" -alias "$alias" \
  -storepass:env MYNEST_LOCAL_PASSWORD | openssl dgst -sha256 -r | awk '{print tolower($1)}')"
[[ "$actual" =~ ^[a-f0-9]{64}$ ]] || fail "Could not read the public certificate."
[[ -z "$cert" || "${cert,,}" == "$actual" ]] || fail "Wrong keystore: certificate does not match the pinned identity."
if [[ -z "$cert" ]]; then
  gh variable set "$cert_name" --repo "$repo" --env "$environment" --body "$actual"
fi
if ! has_secret "$key_name"; then
  base64 < "$key" | tr -d '\r\n' | gh secret set "$key_name" --repo "$repo" --env "$environment"
fi
if ! has_secret "$pass_name"; then
  printf '%s' "$password" | gh secret set "$pass_name" --repo "$repo" --env "$environment"
fi
unset MYNEST_LOCAL_PASSWORD password
printf 'MyNest public certificate SHA-256: %s\n' "$actual"
printf '%s\n' 'Signing inputs configured. Keep an encrypted backup of the keystore and retain its password separately. No build was started.'
