#!/usr/bin/env bash
# Apply display/PWA improvements without rebooting the Android guest.
set -Eeuo pipefail
umask 077
R="$HOME/android-remote"
A="$HOME/android-sdk/platform-tools/adb"
S="$R/scrcpy-linux-x86_64-v5.0.1/scrcpy"
export DISPLAY=:98 SDL_VIDEODRIVER=x11
export XDG_RUNTIME_DIR="/tmp/newman-runtime-$(id -u)"
mkdir -p "$R/logs" "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR"
"$A" start-server </dev/null
exec 9>"$R/start.lock"
flock -w 15 9
trap 'echo "Optimisation failed at line $LINENO; see $R/logs" >&2' ERR
test "$("$A" -s emulator-5554 shell -n getprop sys.boot_completed </dev/null 9>&- | tr -d '\r')" = 1
xdpyinfo -display "$DISPLAY" >/dev/null
echo "[1/4] Building PWA before interrupting any running service..."
repo=/workspaces/Newman-Terminal
git -C "$repo" show origin/main:newman/build-pwa.py > "$R/build-pwa.py"
web="$R/pwa-web"
python3 "$R/build-pwa.py" "$web"
test -s "$web/vnc.html" && test -s "$web/newman.webmanifest"
echo "[2/4] Optimising scrcpy to fill the virtual display..."
"$A" -s emulator-5554 shell -n wm density 240 9>&- </dev/null
"$A" -s emulator-5554 shell -n settings put secure show_ime_with_hard_keyboard 1 9>&- </dev/null
"$A" -s emulator-5554 shell -n cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton 9>&- </dev/null || true
dims="$(xdpyinfo -display "$DISPLAY" | awk '/dimensions:/ && !found {print $2; found=1}')"
width="${dims%x*}"; height="${dims#*x}"
# Avoid a display mode change when it is already correct.
size="$("$A" -s emulator-5554 shell -n wm size 9>&- </dev/null | tr -d '\r' | tail -n 1)"
if [[ "$size" != *"$dims" ]]; then
  "$A" -s emulator-5554 shell -n wm size "$dims" 9>&- </dev/null
fi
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
  info="$(timeout 3 xwininfo -display "$DISPLAY" -name NewmanAndroid 2>/dev/null)" || return 1
  [[ "$info" == *"Map State: IsViewable"* ]]
}
launch() {
  nohup setsid "$S" -s emulator-5554 --window-title=NewmanAndroid --window-borderless \
    --render-driver=software --max-size=1280 --max-fps=30 --video-bit-rate=3M --keyboard=sdk --raw-key-events --no-key-repeat --no-audio \
    "$@" >"$R/logs/native-scrcpy.log" 2>&1 </dev/null 9>&- &
  for i in $(seq 1 20); do window_ready && return 0; sleep 1; done
  return 1
}
stop_scrcpy() {
  local p
  for p in $(display_pids scrcpy); do kill "$p" || true; done
  for i in $(seq 1 10); do display_running scrcpy || return 0; sleep 1; done
  return 1
}
stop_scrcpy
# Explicit sizing avoids the previously observed fullscreen Vulkan focus failure.
if ! launch --window-x=0 --window-y=0 --window-width="$width" --window-height="$height" --always-on-top; then
  echo "Full-size mode did not map; restoring known working window."
  cp "$R/logs/native-scrcpy.log" "$R/logs/optimise-scrcpy-failure.log"
  stop_scrcpy
  launch
fi
xwininfo -display "$DISPLAY" -name NewmanAndroid | grep -E 'Absolute upper-left|Width:|Height:|Map State:'
echo "[3/4] Activating PWA web root..."
# Only stop the existing websockify process on port 6080, not unrelated servers.
pids="$(fuser -n tcp 6080 2>/dev/null || true)"
for pid in $pids; do
  if [[ -r "/proc/$pid/cmdline" ]] && tr '\0' ' ' < "/proc/$pid/cmdline" | grep -q websockify; then
    kill "$pid"
  else
    echo "Unexpected process on port 6080; refusing to stop it." >&2; exit 1
  fi
done
for i in $(seq 1 10); do fuser -n tcp 6080 >/dev/null 2>&1 || break; sleep 1; done
serve() {
  nohup setsid websockify --web="$1" 127.0.0.1:6080 127.0.0.1:5901 >"$R/logs/web.log" 2>&1 </dev/null 9>&- &
  for i in $(seq 1 25); do
    curl -fsS --max-time 2 http://127.0.0.1:6080/vnc.html >/dev/null 2>&1 && return 0
    sleep 1
  done
  return 1
}
if ! serve "$web"; then
  echo "PWA server failed; attempting to restore original noVNC."
  serve /usr/share/novnc
  exit 1
fi
curl -fsS http://127.0.0.1:6080/newman.webmanifest >/dev/null
curl -fsS http://127.0.0.1:6080/newman-sw.js >/dev/null
sudo -n service cloudflared status 9>&- </dev/null || sudo -n service cloudflared start 9>&- </dev/null
echo "[4/4] Testing network connectivity..."
# Re-enable the guest Wi-Fi interface only if it is disabled.
if "$A" -s emulator-5554 shell -n cmd wifi status 9>&- </dev/null 2>/dev/null | grep -qi "Wi-Fi is disabled"; then
  "$A" -s emulator-5554 shell -n svc wifi enable 9>&- </dev/null || true
  sleep 5
fi
curl -fsS --max-time 8 -o /dev/null -w 'Host HTTPS: HTTP %{http_code}\n' https://connectivitycheck.gstatic.com/generate_204 || true
"$A" -s emulator-5554 shell -n 'ip route; dumpsys connectivity | grep -m 3 VALIDATED' 9>&- </dev/null || true
echo "Guest HTTP probe (204 indicates working guest internet):"
timeout 12 "$A" -s emulator-5554 shell -n 'printf "GET /generate_204 HTTP/1.1\r\nHost: connectivitycheck.gstatic.com\r\nConnection: close\r\n\r\n" | toybox nc -w 5 connectivitycheck.gstatic.com 80 | head -n 1' 9>&- </dev/null || true
echo "PWA READY locally. Open https://newman-android.newmanventures.io/ in Chrome."
