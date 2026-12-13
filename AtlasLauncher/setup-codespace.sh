#!/usr/bin/env bash
set -euo pipefail
sudo apt-get update
sudo apt-get install -y openjdk-17-jdk curl unzip ca-certificates
export JAVA_HOME="$(dirname "$(dirname "$(readlink -f /usr/lib/jvm/java-17-openjdk-*/bin/java | head -1)")")"
export ANDROID_HOME="$HOME/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
mkdir -p "$ANDROID_HOME/cmdline-tools" "$HOME/.local/opt"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
  curl -fL --retry 3 https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip -o "$tmp/sdk.zip"
  echo '4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583  sdk.zip' | (cd "$tmp" && sha256sum -c -)
  unzip -q "$tmp/sdk.zip" -d "$tmp/sdk"
  mv "$tmp/sdk/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
sdk="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
# Review and accept SDK licenses interactively.
"$sdk" --sdk_root="$ANDROID_HOME" --licenses
"$sdk" --sdk_root="$ANDROID_HOME" 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0'
if [[ ! -x "$HOME/.local/opt/gradle-8.9/bin/gradle" ]]; then
  curl -fL --retry 3 https://services.gradle.org/distributions/gradle-8.9-bin.zip -o "$tmp/gradle.zip"
  curl -fL --retry 3 https://services.gradle.org/distributions/gradle-8.9-bin.zip.sha256 -o "$tmp/gradle.sha256"
  printf '%s  gradle.zip\n' "$(cat "$tmp/gradle.sha256")" | (cd "$tmp" && sha256sum -c -)
  unzip -q "$tmp/gradle.zip" -d "$HOME/.local/opt"
fi
cat > "$HOME/.atlas-build-env" <<ENV
export JAVA_HOME="$JAVA_HOME"
export ANDROID_HOME="$ANDROID_HOME"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$HOME/.local/opt/gradle-8.9/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:\$JAVA_HOME/bin:\$PATH"
ENV
source "$HOME/.atlas-build-env"
gradle --version
