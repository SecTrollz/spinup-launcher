#!/bin/sh
# Run this on YOUR computer. It makes the key that signs the app and stores it in
# this repository's "release" environment secrets. Needs keytool (any JDK) and gh.
# Keep the .p12 file and password somewhere safe: without them you cannot update the app.
set -eu
umask 077
REPO=${1:-SecTrollz/spinup-launcher}
FILE="$HOME/spinup-release.p12"
[ ! -e "$FILE" ] || { echo "$FILE already exists; not overwriting it" >&2; exit 1; }
printf 'New key password (12+ characters): ' >&2
stty -echo; read -r PASS; stty echo; echo >&2
[ "${#PASS}" -ge 12 ] || { echo "too short" >&2; exit 1; }
export PASS
# Only the main branch may use the key.
gh api -X PUT "repos/$REPO/environments/release" --input - >/dev/null <<'JSON'
{"deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}}
JSON
gh api "repos/$REPO/environments/release/deployment-branch-policies" --jq '.branch_policies[].name' | grep -qx main ||
    gh api -X POST "repos/$REPO/environments/release/deployment-branch-policies" -f name=main >/dev/null
keytool -genkeypair -keystore "$FILE" -storetype PKCS12 -storepass:env PASS \
    -alias spinup -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Spinup Launcher"
base64 < "$FILE" | tr -d '\n' | gh secret set SPINUP_KEYSTORE_B64 --env release --repo "$REPO"
printf '%s' "$PASS" | gh secret set SPINUP_KEYSTORE_PASSWORD --env release --repo "$REPO"
keytool -list -v -keystore "$FILE" -storepass:env PASS | grep 'SHA256:'
echo "Saved $FILE. The SHA256 line above identifies your builds."
