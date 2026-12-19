#!/usr/bin/env bash
set -euo pipefail
unsigned="$1" version="$2" out="$3"
tools="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)"

badging="$("$tools/aapt2" dump badging "$unsigned")"
field() { sed -n "s/^package:.* $1='\([^']*\)'.*/\1/p" <<<"$badging"; }
if [[ "$(field versionName)" != "$version" ]]; then
    echo "The tag is for $version, but versionName is $(field versionName)" >&2
    exit 1
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
(umask 077 && base64 -d <<<"$KEYSTORE_BASE64" >"$work/keystore")

mkdir -p "$out"
"$tools/apksigner" sign --ks "$work/keystore" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass env:KEYSTORE_PASSWORD --key-pass env:KEY_PASSWORD \
    --v4-signing-enabled false --out "$out/familyphotos.apk" "$unsigned"

certs="$("$tools/apksigner" verify --print-certs "$out/familyphotos.apk")"
if ! grep -qi "certificate SHA-256 digest: $CERT_SHA256\$" <<<"$certs"; then
    rm "$out/familyphotos.apk"
    echo "Signed with the wrong key: installed apps would refuse this update" >&2
    exit 1
fi

jq -n --argjson code "$(field versionCode)" --arg name "$version" \
    '{versionCode: $code, versionName: $name}' | tee "$out/version.json"
