#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
INPUT="$(realpath "${1:?Usage: bash build.sh /path/to/dev-keyboard-cycle1.apk}")"
WORK="$PWD/.build"
OUT="$PWD/dist"
mkdir -p "$WORK" "$OUT"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-sdk}}"
BT="$SDK/build-tools/35.0.0"
if [[ ! -x "$BT/d8" || ! -f "$SDK/platforms/android-35/android.jar" ]]; then
  command -v sdkmanager >/dev/null || { echo "Android SDK 35 and build-tools 35.0.0 required"; exit 1; }
  sdkmanager --sdk_root="$SDK" "platforms;android-35" "build-tools;35.0.0"
fi
for cmd in java javac jar python3 zip unzip keytool curl; do command -v "$cmd" >/dev/null; done
APKTOOL="$WORK/apktool.jar"
if [[ ! -s "$APKTOOL" ]]; then
  curl -fL --retry 3 https://github.com/iBotPeaches/Apktool/releases/download/v2.11.1/apktool_2.11.1.jar -o "$APKTOOL"
fi
test -s "$INPUT"
unzip -tq "$INPUT"
java -jar "$APKTOOL" d -f -r "$INPUT" -o "$WORK/decoded"
python3 patch.py "$WORK/decoded"
rm -rf "$WORK/classes" "$WORK/dex"
mkdir -p "$WORK/classes" "$WORK/dex"
javac -source 8 -target 8 -classpath "$SDK/platforms/android-35/android.jar" -d "$WORK/classes" KeyboardUpgrade.java
jar cf "$WORK/helper.jar" -C "$WORK/classes" .
"$BT/d8" --min-api 26 --lib "$SDK/platforms/android-35/android.jar" --output "$WORK/dex" "$WORK/helper.jar"
java -jar "$APKTOOL" b "$WORK/decoded" -o "$WORK/unsigned.apk"
python3 - "$WORK" "$INPUT" <<'PY'
import pathlib,sys,zipfile,re,copy
w=pathlib.Path(sys.argv[1]); src=pathlib.Path(sys.argv[2]); dst=w/'merged.apk'
with zipfile.ZipFile(src) as original, zipfile.ZipFile(w/'unsigned.apk') as patched, zipfile.ZipFile(dst,'w') as out:
    names=original.namelist()
    assert len(names)==len(set(names)), "Duplicate original entries"
    assert 'classes3.dex' in names and 'classes3.dex' in patched.namelist()
    ids=[int(m.group(1) or 1) for n in names if (m:=re.fullmatch(r'classes(\d*)\.dex',n))]
    for info in original.infolist():
        n=info.filename
        if re.match(r'^META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))"$BT/zipalign" -P 16 -f 4 "$WORK/merged.apk" "$WORK/aligned.apk"
KEYSTORE="${KEYSTORE:-$HOME/.android/dev-keyboard-upgrade.jks}"
mkdir -p "$(dirname "$KEYSTORE")"
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias keyboard -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Dev Keyboard Test"
fi
APK="$OUT/dev-keyboard-rebuild-v2.apk"
"$BT/apksigner" sign --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --ks "$KEYSTORE" --ks-key-alias keyboard --ks-pass pass:android --key-pass pass:android --out "$APK" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs --min-sdk-version 26 --max-sdk-version 35 "$APK"
"$BT/zipalign" -c -P 16 -v 4 "$APK"
unzip -tq "$APK"
"$BT/aapt" dump badging "$APK" > "$OUT/badging.txt"
sed -n '1,10p' "$OUT/badging.txt"
if command -v adb >/dev/null && adb get-state 2>/dev/null | grep -qx device; then
  adb install -r "$APK"
else
  echo "No connected Android device: install validation outstanding."
fi
sha256sum "$APK"
echo "Static verification complete: $APK"
echo "Install and test on Android before claiming runtime verification."
,n,re.I):continue
        data=patched.read(n) if n=='classes3.dex' else original.read(n)
        i=copy.copy(info); i.extra=b''
        if n=='resources.arsc' or n.startswith('lib/') and n.endswith('.so'):
            i.compress_type=zipfile.ZIP_STORED
        out.writestr(i,data)
    out.write(w/'dex/classes.dex',f'classes{max(ids)+1}.dex',compress_type=zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(src) as original, zipfile.ZipFile(dst) as result:
    for n in original.namelist():
        if not n.startswith('META-INF/') and n!='classes3.dex':
            assert original.read(n)==result.read(n),n
    assert original.read('classes3.dex')!=result.read('classes3.dex')
print("Original manifest, resources, native libraries and other DEX payloads preserved")
PY
"$BT/zipalign" -P 16 -f 4 "$WORK/merged.apk" "$WORK/aligned.apk"
KEYSTORE="${KEYSTORE:-$HOME/.android/dev-keyboard-upgrade.jks}"
mkdir -p "$(dirname "$KEYSTORE")"
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias keyboard -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Dev Keyboard Test"
fi
APK="$OUT/dev-keyboard-upgraded.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias keyboard --ks-pass pass:android --key-pass pass:android --out "$APK" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK"
"$BT/zipalign" -c -P 16 -v 4 "$APK"
unzip -tq "$APK"
"$BT/aapt" dump badging "$APK" | head -30
sha256sum "$APK"
echo "Static verification complete: $APK"
echo "Install and test on Android before claiming runtime verification."
