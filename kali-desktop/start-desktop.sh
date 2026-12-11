#!/usr/bin/env bash
set -euo pipefail
: "${VNC_PASSWORD:?Set VNC_PASSWORD to a strong password}"
mkdir -p "$HOME/.vnc"
printf '%s\n' "$VNC_PASSWORD" | vncpasswd -f > "$HOME/.vnc/passwd"
chmod 600 "$HOME/.vnc/passwd"
cat > "$HOME/.vnc/xstartup" <<'EOF'
#!/bin/sh
unset SESSION_MANAGER
unset DBUS_SESSION_BUS_ADDRESS
exec dbus-launch --exit-with-session startxfce4
EOF
chmod +x "$HOME/.vnc/xstartup"
vncserver :1 -geometry 1280x800 -depth 24 -localhost yes
exec websockify --web=/usr/share/novnc/ 0.0.0.0:6080 localhost:5901
