#!/usr/bin/env bash
# Independent lightweight desktop; does not stop or reboot Android.
set -Eeuo pipefail
umask 077
R="$HOME/android-remote"; D="$R/desktop"; L="$D/logs"
mkdir -p "$L" "$D/config" "$D/bin"
export DISPLAY=:99
export XDG_RUNTIME_DIR="/tmp/newman-desktop-$(id -u)"
mkdir -p "$XDG_RUNTIME_DIR"; chmod 700 "$XDG_RUNTIME_DIR"
exec 9>"$D/start.lock"
flock -w 15 9
trap 'echo "Desktop startup failed at line $LINENO; logs: $L" >&2' ERR
test -s "$R/vnc.pass"
missing=()
for p in xterm pcmanfm mousepad htop python3-tk wmctrl dbus-x11 x11-xserver-utils fonts-dejavu-core; do
  if ! dpkg-query -W -f='${Status}' "$p" 2>/dev/null | grep -q 'install ok installed'; then missing+=("$p"); fi
done
if (("${#missing[@]}")); then
  echo "Installing missing lightweight desktop tools..."
  sudo -n apt-get update 9>&-
  sudo -n apt-get install -y --no-install-recommends "${missing[@]}" 9>&-
fi
for b in fluxbox Xvfb xdpyinfo x11vnc websockify curl; do command -v "$b" >/dev/null; done
# Defaults to landscape, with a portrait option for phones.
geometry="${NEWMAN_DESKTOP_SIZE:-1280x800}"
[[ "$geometry" =~ ^[0-9]{3,4}x[0-9]{3,4}$ ]] || { echo "Invalid desktop dimensions"; exit 1; }
cat > "$D/config/init" <<EOF
session.menuFile: $D/config/menu
session.keyFile: $D/config/keys
session.appsFile: $D/config/apps
session.screen0.workspaces: 2
session.screen0.workspaceNames: Work,Tools
session.screen0.toolbar.visible: true
session.screen0.toolbar.autoHide: false
session.screen0.toolbar.placement: BottomCenter
session.screen0.toolbar.widthPercent: 100
session.screen0.toolbar.height: 36
session.screen0.toolbar.tools: workspacename, iconbar, systemtray, clock
session.screen0.focusModel: ClickFocus
session.screen0.fullMaximization: false
EOF
cat > "$D/config/menu" <<EOF
[begin] (Newman Desktop)
  [exec] (Terminal) {$D/bin/terminal}
  [exec] (Repository files) {pcmanfm /workspaces/Newman-Terminal}
  [exec] (Text editor) {mousepad}
  [exec] (System monitor) {$D/bin/terminal htop}
  [exec] (Git status) {$D/bin/terminal bash -c 'git status; exec bash'}
  [exec] (Service status) {$D/bin/terminal $D/bin/status}
  [exec] (Android window) {$D/bin/android}
  [exec] (Control panel) {python3 $D/panel.py}
  [reconfig] (Reload desktop)
[end]
EOF
cat > "$D/config/keys" <<EOF
OnDesktop Mouse3 :RootMenu
Mod1 F1 :Exec $D/bin/terminal
Mod1 F2 :Exec pcmanfm /workspaces/Newman-Terminal
Mod1 F4 :Close
Mod1 Tab :NextWindow
EOF
touch "$D/config/apps"
cat > "$D/bin/terminal" <<'EOF'
#!/usr/bin/env bash
cd /workspaces/Newman-Terminal
if (($#)); then exec xterm -fa 'DejaVu Sans Mono' -fs 13 -geometry 82x26 -bg '#111923' -fg '#e5edf5' -e "$@"; fi
exec xterm -fa 'DejaVu Sans Mono' -fs 13 -geometry 82x26 -bg '#111923' -fg '#e5edf5'
EOF
cat > "$D/bin/status" <<'EOF'
#!/usr/bin/env bash
echo '=== HOST ==='; uptime; free -h; df -h /tmp /workspaces
echo '=== ANDROID ==='; "$HOME/android-sdk/platform-tools/adb" devices
echo '=== LISTENING PORTS ==='; ss -lnt | grep -E ':590[12]|:608[01]' || true
echo '=== TUNNEL ==='; sudo -n service cloudflared status || true
echo; read -rp 'Press Enter to close...' _
EOF
cat > "$D/bin/android" <<'EOF'
#!/usr/bin/env bash
R="$HOME/android-remote"
if wmctrl -a NewmanDesktopPhone; then exit 0; fi
if ! "$HOME/android-sdk/platform-tools/adb" -s emulator-5554 get-state 2>/dev/null | grep -q device; then
  exec "$R/desktop/bin/terminal" bash -c 'echo "Start Android using newman/start.sh first."; read -r'
fi
export SDL_VIDEODRIVER=x11
exec "$R/scrcpy-linux-x86_64-v5.0.1/scrcpy" -s emulator-5554 --window-title=NewmanDesktopPhone --max-size=960 --max-fps=25 --video-bit-rate=2M --render-driver=software --no-audio
EOF
chmod 700 "$D/bin/"*
cat > "$D/panel.py" <<'PY'
import os, subprocess, tkinter as tk
from pathlib import Path
d=Path.home()/"android-remote/desktop"
root=tk.Tk()
root.title("Newman Control Centre")
root.configure(bg="#111923")
root.geometry("460x350+24+24")
def run(*args):
    subprocess.Popen([str(a) for a in args],start_new_session=True)
def button(name, *args):
    tk.Button(root,text=name,command=lambda:run(*args),font=("DejaVu Sans",12),bg="#24384a",fg="#e5edf5",activebackground="#366078",activeforeground="white",relief="flat",pady=5).pack(fill="x",padx=18,pady=3)
tk.Label(root,text="NEWMAN  /  CONTROL CENTRE",bg="#111923",fg="#80d7df",font=("DejaVu Sans",15,"bold")).pack(pady=12)
button("Terminal",d/"bin/terminal")
button("Repository files","pcmanfm","/workspaces/Newman-Terminal")
button("Text editor","mousepad")
button("System monitor",d/"bin/terminal","htop")
button("Service and network status",d/"bin/terminal",d/"bin/status")
button("Android phone (optional)",d/"bin/android")
root.mainloop()
PY
launch() { local name="$1"; shift; nohup setsid "$@" >"$L/$name.log" 2>&1 </dev/null 9>&- & }
if ! xdpyinfo -display "$DISPLAY" >/dev/null 2>&1; then
  launch xvfb Xvfb "$DISPLAY" -screen 0 "${geometry}x24" -nolisten tcp
fi
for i in $(seq 1 15); do xdpyinfo -display "$DISPLAY" >/dev/null 2>&1 && break; sleep 1; done
xdpyinfo -display "$DISPLAY" >/dev/null
if ! wmctrl -m >/dev/null 2>&1; then launch fluxbox fluxbox -display "$DISPLAY" -rc "$D/config/init"; fi
for i in $(seq 1 15); do wmctrl -m >/dev/null 2>&1 && break; sleep 1; done
wmctrl -m
xsetroot -solid '#0b1420'
if ! wmctrl -a 'Newman Control Centre' 2>/dev/null; then launch panel python3 "$D/panel.py"; fi
if ! ss -lntH 'sport = :5902' | grep -q LISTEN; then
  launch vnc x11vnc -display "$DISPLAY" -localhost -forever -shared -rfbauth "$R/vnc.pass" -rfbport 5902 -norepeat -skip_dups -wait 15 -defer 15
fi
if ! curl -fsS --max-time 2 http://127.0.0.1:6081/vnc.html >/dev/null 2>&1; then
  launch web websockify --web=/usr/share/novnc 127.0.0.1:6081 127.0.0.1:5902
fi
for i in $(seq 1 20); do curl -fsS --max-time 2 http://127.0.0.1:6081/vnc.html >/dev/null 2>&1 && break; sleep 1; done
curl -fsS http://127.0.0.1:6081/vnc.html >/dev/null
python3 - <<'PY'
import socket
with socket.create_connection(("127.0.0.1",5902),5) as s:
    assert s.makefile("rb").read(12).startswith(b"RFB ")
PY
echo "DESKTOP READY locally on port 6081. Forward privately in Codespaces Ports panel."
echo "Existing Android stream (6080) left untouched."
echo "http://localhost:6081"
