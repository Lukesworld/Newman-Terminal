#!/usr/bin/env bash
# Manual cold checkpoint. This stops Android; run before deliberately stopping the Codespace.
set -Eeuo pipefail
umask 077
remote="$HOME/android-remote"
root="/tmp/newman-android-$(id -u)"
dest="/workspaces/.newman-backups"
adb="$HOME/android-sdk/platform-tools/adb"
mkdir -p "$dest"
chmod 700 "$dest"
exec 9>"$remote/start.lock"
flock -w 180 9
test -s "$root/avd/NewmanAndroidTemp.ini" || { echo "No virtual disk to save"; exit 1; }
if "$adb" devices | grep -q '^emulator-5554[[:space:]]'; then
  "$adb" -s emulator-5554 shell sync || true
  "$adb" -s emulator-5554 emu kill
fi
for i in $(seq 1 30); do
  if ! pgrep -f 'qemu-system.*NewmanAndroidTemp' >/dev/null && ! "$adb" devices | grep -q '^emulator-5554[[:space:]]'; then break; fi
  sleep 2
done
if pgrep -f 'qemu-system.*NewmanAndroidTemp' >/dev/null || "$adb" devices | grep -q '^emulator-5554[[:space:]]'; then echo "Emulator has not stopped; refusing live disk backup"; exit 1; fi
free_kb=$(df -Pk "$dest" | awk 'NR==2{print $4}')
reserve=1048576
(( free_kb > reserve + 262144 )) || { echo "Insufficient persistent storage"; exit 1; }
tmp=$(mktemp "$dest/.newman-avd.XXXXXX")
trap 'rm -f "$tmp"' EXIT
# Bound output size to leave at least 1 GiB headroom; previous checkpoint is retained on failure.
(ulimit -f "$(( (free_kb-reserve)/2 ))"; tar --sparse -czf "$tmp" -C "$root" avd)
gzip -t "$tmp"
mv -f "$tmp" "$dest/newman-avd.tar.gz"
ls -lh "$dest/newman-avd.tar.gz"
echo "Checkpoint saved. Android is stopped; start again or stop the Codespace."
