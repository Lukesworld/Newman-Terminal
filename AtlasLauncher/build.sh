#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
[[ ! -f "$HOME/.atlas-build-env" ]] || source "$HOME/.atlas-build-env"
command -v gradle >/dev/null || { echo 'Run bash setup-codespace.sh first'; exit 1; }
# Test-only signing uses the Android debug keystore. Release distribution requires a private release key.
gradle --no-daemon :app:assembleDebug :app:lintDebug
apk=app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs "$apk"
mkdir -p dist
cp "$apk" dist/Atlas-test.apk
sha256sum dist/Atlas-test.apk | tee dist/Atlas-test.apk.sha256
