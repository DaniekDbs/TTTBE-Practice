#!/usr/bin/env bash
set -euo pipefail
test "$#" = 2 || { echo 'Usage: bash tools/sign-edition.sh UNSIGNED.apk DESTINATION.apk' >&2; exit 2; }
keys=${TTTBE_SIGNING_DIR:?Set this to the private directory containing the edition key, password file and certificate lineage}
sdk=${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.1.0
legacy=${TTTBE_LEGACY_KEYSTORE:-$HOME/.android/debug.keystore}
test ! -e "$2" || { echo 'Refusing to overwrite an existing signed artifact.' >&2; exit 1; }
mkdir -p "$(dirname "$2")"
"$sdk/apksigner" sign --out "$2" --rotation-min-sdk-version 28 --lineage "$keys/edition.lineage" \
    --ks "$legacy" --ks-key-alias androiddebugkey --ks-pass pass:android --next-signer \
    --ks "$keys/release.p12" --ks-key-alias edition --ks-pass "file:$keys/store.pass" "$1"
"$sdk/apksigner" verify --min-sdk-version 28 --verbose --print-certs "$2"
