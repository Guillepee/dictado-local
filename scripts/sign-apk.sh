#!/usr/bin/env bash
# Sign only in the trusted release job, with a persistent user-owned PKCS12 key.
set -euo pipefail
umask 077
: "${DICTADO_KEYSTORE_BASE64:?Missing keystore secret}"
: "${DICTADO_KEYSTORE_PASSWORD:?Missing password secret}"
: "${DICTADO_CERT_SHA256:?Missing certificate fingerprint}"
: "${ANDROID_HOME:?Missing Android SDK}"
input="${1:?Unsigned APK path}"
output="${2:?Signed APK path}"
apksigner="$ANDROID_HOME/build-tools/35.0.0/apksigner"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
printf '%s' "$DICTADO_KEYSTORE_BASE64" | base64 --decode > "$tmp/signing.p12"
"$apksigner" sign --ks "$tmp/signing.p12" --ks-type PKCS12 --ks-key-alias dictado-local \
  --ks-pass env:DICTADO_KEYSTORE_PASSWORD --key-pass env:DICTADO_KEYSTORE_PASSWORD \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$output" "$input"
cert="$("$apksigner" verify --verbose --print-certs "$output")"
fingerprint="$(printf '%s\n' "$cert" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | tr '[:upper:]' '[:lower:]')"
expected="$(printf '%s' "$DICTADO_CERT_SHA256" | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')"
if [[ ! "$fingerprint" =~ ^[a-f0-9]{64}$ || "$fingerprint" != "$expected" ]]; then
  rm -f "$output"
  echo "Signing certificate does not match the pinned fingerprint." >&2
  exit 1
fi
printf '%s\n' "$cert"
