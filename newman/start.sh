#!/usr/bin/env bash
# Restore the existing Newman Android development environment. No credential material here.
set -Eeuo pipefail
umask 077
export ANDROID_HOME="$HOME/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_AVD_HOME="/tmp/newman-android-$(id -u)/avd"
export DISPLAY=:98
export XDG_RUNTIME_DIR="/tmp/newman-runtime-$(id -u)"
export SDL_VIDEODRIVER=x11
remote="$HOME/android-remote"
logs="$remote/logs"
webroot=/usr/share/novnc
if [[ -s "$remote/pwa-web/newman.webmanifest" && -s "$remote/pwa-web/vnc.html" ]]; then
  webroot="$remote/pwa-web"
fi
adb="$ANDROID_HOME/platform-tools/adb"
emulator="$ANDROID_HOME/emulator/emulator"
scrcpy="$remote/scrcpy-linux-x86_64-v5.0.1/scrcpy"
mkdir -p "$logs" "$ANDROID_AVD_HOME" "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR"
test -x "$adb" || { echo "Missing ADB: $adb"; exit 1; }
# Start the persistent ADB daemon before acquiring the lock.
"$adb" start-server </dev/null
exec 9>"$remote/start.lock"
flock -w 180 9
trap 'echo "Startup failed at line $LINENO; inspect $logs" >&2' ERR
for bin in "$adb" "$emulator" "$scrcpy"; do test -x "$bin" || { echo "Missing: $bin"; exit 1; }; done
for bin in Xvfb xdpyinfo xwininfo fluxbox x11vnc websockify curl python3; do command -v "$bin" >/dev/null || { echo "Missing: $bin"; exit 1; }; done
test -r "$remote/vnc.pass" || { echo "Missing VNC password file; run x11vnc -storepasswd first"; exit 1; }
sudo -n true
if ! test -r /dev/kvm || ! test -w /dev/kvm; then
  sudo -n setfacl -m "u:$(id -un):rw" /dev/kvm
fi
test -r /dev/kvm && test -w /dev/kvm
name=NewmanAndroidTemp
backup="/workspaces/.newman-backups/newman-avd.tar.gz"
if ! test -s "$ANDROID_AVD_HOME/$name.ini" && test -s "$backup"; then
  echo "Restoring last manually saved cold checkpoint."
  gzip -t "$backup"
  tar -xzf "$backup" -C "$(dirname "$ANDROID_AVD_HOME")"
  test -s "$ANDROID_AVD_HOME/$name.ini"
fi
if ! test -s "$ANDROID_AVD_HOME/$name.ini"; then
  avdmanager="$(find "$ANDROID_HOME/cmdline-tools" -type f -name avdmanager -print -quit)"
  test -n "$avdmanager"
  echo "Temporary AVD missing. Creating a fresh Android 13 environment; previous guest data is not restored."
  printf 'no\n' | "$avdmanager" create avd -n "$name" -k 'system-images;android-33;default;x86_64'
fi
if ! "$adb" devices 9>&- </dev/null | grep -q '^emulator-5554[[:space:]]'; then
  if pgrep -f 'qemu-system.*NewmanAndroidTemp' >/dev/null; then
    echo "Emulator process exists; waiting for ADB registration."
  else
    nohup setsid "$emulator" -avd "$name" -port 5554 -cores 4 -memory 8192 -partition-size 16384 -gpu swiftshader -accel on -no-window -no-snapshot -no-audio >"$logs/emulator-start.log" 2>&1 </dev/null 9>&- &
  fi
fi
echo "Waiting for Android boot completion..."
ready=0
for i in $(seq 1 90); do
  if test "$(timeout 10 "$adb" -s emulator-5554 shell -n getprop sys.boot_completed 9>&- </dev/null 2>/dev/null | tr -d '\r' || true)" = 1; then ready=1; break; fi
  echo "Boot check $i/90: not ready"
  sleep 3
done
test "$ready" = 1 || { echo "Android did not finish booting"; exit 1; }
# Check the actual mapped window directly, not a pipefail-sensitive tree/grep pipeline.
display_pids() {
  local p
  for p in $(pgrep -u "$(id -u)" -x "$1" || true); do
    if [[ -r "/proc/$p/environ" ]] &&
       tr '\0' '\n' < "/proc/$p/environ" 2>/dev/null | grep -Fx "DISPLAY=$DISPLAY" >/dev/null; then
      printf '%s\n' "$p"
    fi
  done
  return 0
}
display_running() { [[ -n "$(display_pids "$1")" ]]; }
window_ready() {
  local info
  info="$(timeout 5 xwininfo -display "$DISPLAY" -name NewmanAndroid 2>/dev/null)" || return 1
  [[ "$info" == *"Map State: IsViewable"* ]]
}
echo "Android booted; starting display services..."
"$adb" -s emulator-5554 shell -n wm density 240 9>&- </dev/null
"$adb" -s emulator-5554 shell -n settings put secure show_ime_with_hard_keyboard 1 9>&- </dev/null
"$adb" -s emulator-5554 shell -n cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton 9>&- </dev/null || true
if ! window_ready; then
  "$adb" -s emulator-5554 shell -n wm size 720x1600 9>&- </dev/null
fi
if ! xdpyinfo -display "$DISPLAY" >/dev/null 2>&1; then
  nohup setsid Xvfb "$DISPLAY" -screen 0 720x1600x24 -nolisten tcp >"$logs/native-display.log" 2>&1 </dev/null 9>&- &
fi
for i in $(seq 1 20); do xdpyinfo -display "$DISPLAY" >/dev/null 2>&1 && break; sleep 1; done
xdpyinfo -display "$DISPLAY" >/dev/null
if ! display_running fluxbox; then
  nohup setsid fluxbox -display "$DISPLAY" >"$logs/native-wm.log" 2>&1 </dev/null 9>&- &
  sleep 2
fi
if ! window_ready; then
  if ! display_running scrcpy; then
    nohup setsid "$scrcpy" -s emulator-5554 --window-title=NewmanAndroid --window-borderless --window-x=0 --window-y=0 --window-width=720 --window-height=1600 --always-on-top --render-driver=software --max-size=1280 --max-fps=30 --video-bit-rate=3M --keyboard=sdk --raw-key-events --no-key-repeat --no-audio >"$logs/native-scrcpy.log" 2>&1 </dev/null 9>&- &
  fi
  for i in $(seq 1 30); do window_ready && break; sleep 1; done
fi
if ! window_ready; then
  echo "scrcpy window is not visible; last scrcpy log:" >&2
  tail -30 "$logs/native-scrcpy.log" >&2 || true
  exit 1
fi
echo "scrcpy window verified; starting VNC and WebSockify..."
if ! ss -lntH "sport = :5901" | grep LISTEN >/dev/null; then
  nohup setsid x11vnc -display "$DISPLAY" -localhost -forever -shared -rfbauth "$remote/vnc.pass" -rfbport 5901 -nocursor -norepeat -skip_dups -wait 10 -defer 10 >"$logs/native-vnc.log" 2>&1 </dev/null 9>&- &
fi
if ! curl -fsS --max-time 3 http://127.0.0.1:6080/vnc.html >/dev/null 2>&1; then
  nohup setsid websockify --web="$webroot" 127.0.0.1:6080 127.0.0.1:5901 >"$logs/web.log" 2>&1 </dev/null 9>&- &
fi
for i in $(seq 1 20); do curl -fsS --max-time 3 http://127.0.0.1:6080/vnc.html >/dev/null 2>&1 && break; sleep 1; done
curl -fsS --max-time 5 http://127.0.0.1:6080/vnc.html >/dev/null 2>&1
python3 - <<'PY'
import socket
with socket.create_connection(("127.0.0.1",5901),5) as s:
    assert s.makefile("rb").read(12).startswith(b"RFB "), "VNC handshake failed"
PY
if ! sudo -n service cloudflared status 9>&- </dev/null >/dev/null 2>&1; then
  sudo -n service cloudflared start 9>&- </dev/null
fi
sudo -n service cloudflared status 9>&- </dev/null
echo "READY: Android booted, scrcpy window present, VNC and local noVNC reachable. Verify public tunnel in browser."
