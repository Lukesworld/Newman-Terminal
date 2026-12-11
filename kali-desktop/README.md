# Kali graphical desktop
This branch provides Kali Rolling, XFCE, TigerVNC, and noVNC.

## GitHub Codespaces
Create a Codespace from this branch. Set the Codespaces secret `VNC_PASSWORD` to a strong unique password before starting. Forward port 6080 with **Private** visibility, then open `/vnc.html` on the forwarded URL. If the desktop did not start, run `/usr/local/bin/start-desktop` in the Codespace terminal after setting `VNC_PASSWORD`.

Codespaces retains workspace files while the Codespace exists; deleting the Codespace deletes its local storage. The Docker image preserves installed packages baked into the image, but not subsequent apt installations. Rebuild the image to retain package changes. A Docker volume or external storage is needed for portable persistence across hosts.

## Security
Never expose port 6080 publicly. VNC uses a password, but the noVNC service in this setup is plain HTTP internally; rely on Codespaces HTTPS forwarding with private visibility. The workflow smoke test uses a temporary test password only on localhost and is not a public service.

## CI
The Actions workflow builds the image and verifies noVNC, XFCE and VNC startup. It does not prove an interactive browser session or cross-session persistence.
