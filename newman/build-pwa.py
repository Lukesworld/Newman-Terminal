#!/usr/bin/env python3
"""Create an installable, same-origin noVNC web app from the installed client."""
import json, pathlib, re, shutil, struct, sys, zlib, math
root = pathlib.Path(sys.argv[1]).expanduser()
src = pathlib.Path("/usr/share/novnc")
assert (src / "vnc.html").is_file(), "Missing noVNC installation"
root.mkdir(parents=True, exist_ok=True)
shutil.copytree(src, root, symlinks=False, dirs_exist_ok=True)
url = "/vnc.html?autoconnect=true&resize=scale&clip=false&quality=6&compression=2&show_dot=false&reconnect=false"
manifest = {
    "id": "/newman-android", "name": "Newman Android", "short_name": "Newman",
    "description": "Private cloud Android handset", "start_url": url, "scope": "/",
    "display": "fullscreen", "display_override": ["fullscreen", "standalone"],
    "orientation": "portrait", "theme_color": "#080d15", "background_color": "#080d15",
    "icons": [{"src": "/newman-%d.png" % n, "sizes": "%dx%d" % (n,n),
               "type": "image/png", "purpose": "any"} for n in (192,512)]
}
(root/"newman.webmanifest").write_text(json.dumps(manifest,indent=2))
def chunk(t,d):
    return struct.pack(">I",len(d))+t+d+struct.pack(">I",zlib.crc32(t+d)&0xffffffff)
def icon(n):
    pixels=bytearray()
    for y in range(n):
        pixels.append(0)
        for x in range(n):
            u,v=(x+.5)/n,(y+.5)/n
            # Geometric N in a softly coloured square, with a safe icon margin.
            d1=abs(u-.34); d2=abs(u-.66)
            diag=abs(u-(.34+(v-.30)*.8))
            mark=(.28<v<.72 and (d1<.045 or d2<.045 or (.34<u<.66 and diag<.05)))
            shade=(int(12+14*v),int(21+21*v),int(35+30*v))
            pixels.extend((105,213,225) if mark else shade)
    png=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",n,n,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(pixels,9))+chunk(b"IEND",b"")
    (root/("newman-%d.png"%n)).write_bytes(png)
for n in (192,512): icon(n)
html=(root/"vnc.html").read_text()
html=re.sub(r"""<link\b[^>]*\brel\s*=\s*["']manifest["'][^>]*>""","",html,flags=re.I)
html=re.sub(r"<title>.*?</title>","<title>Newman Android</title>",html,count=1,flags=re.I|re.S)
html=html.replace("</head>",'''<link rel="manifest" href="/newman.webmanifest" crossorigin="use-credentials">
<meta name="theme-color" content="#080d15">
<link rel="apple-touch-icon" href="/newman-192.png">
<script defer src="/newman-pwa.js?v=3"></script>
</head>''',1)
(root/"vnc.html").write_text(html)
(root/"index.html").write_text('''<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Newman Android</title>
<meta name="theme-color" content="#080d15">
<link rel="manifest" href="/newman.webmanifest" crossorigin="use-credentials">
<link rel="apple-touch-icon" href="/newman-192.png">
<script defer src="/newman-pwa.js?v=3"></script>
<style>body{margin:0;min-height:100dvh;background:#080d15;color:#e1edf5;display:grid;place-items:center;font:16px system-ui}main{max-width:380px;padding:28px;text-align:center}img{border-radius:24px}h1{font-size:28px}p{line-height:1.5;color:#b1c4d4}a,button{display:block;box-sizing:border-box;width:100%;padding:14px;margin:12px 0;border:1px solid #446478;border-radius:12px;background:#192c3b;color:#e1edf5;text-decoration:none;font:inherit}button[hidden]{display:none}#open{background:#69d5e1;color:#08151b}small{color:#b1c4d4}</style></head>
<body><main><img src="/newman-192.png" width="96" height="96" alt=""><h1>Newman Android</h1>
<p>Your private cloud handset.</p>
<a id="open" href="'''+url.replace("&","&amp;")+'''">Open Android</a>
<button id="install" type="button" hidden>Install Newman</button>
<p id="install-status" role="status">To install, use Chrome's menu and select Add to Home screen or Install app. If installation is restricted, open Android in this browser.</p>
<small id="worker-status"></small></main></body></html>''')
(root/"newman-pwa.js").write_text("""// Keep the remote session and keyboard controls in upstream noVNC.
// For the mobile IME textarea, allow the browser to insert printable text
// but prevent noVNC from separately forwarding its printable key events.
// Leave navigation, shortcuts, backspace and hardware canvas input alone.
function mobileTextKey(event) {
  if (!matchMedia('(any-pointer: coarse)').matches) return;
  if (!event.target || event.target.id !== 'noVNC_keyboardinput') return;
  if (event.ctrlKey || event.altKey || event.metaKey) return;
  if (typeof event.key === 'string' && Array.from(event.key).length === 1) {
    event.stopImmediatePropagation();
  }
}
window.addEventListener('keydown', mobileTextKey, true);
window.addEventListener('keyup', mobileTextKey, true);
let pendingInstall;
const install = document.getElementById('install');
const status = document.getElementById('install-status');
const workerStatus = document.getElementById('worker-status');
window.addEventListener('beforeinstallprompt', event => {
  if (!install) return;
  event.preventDefault();
  pendingInstall = event;
  install.hidden = false;
  if (status) status.textContent = 'Newman is ready to install.';
});
if (install) install.addEventListener('click', async () => {
  if (!pendingInstall) return;
  try {
    await pendingInstall.prompt();
    const choice = await pendingInstall.userChoice;
    if (status) status.textContent = choice.outcome === 'accepted' ? 'Installation accepted.' : 'Installation dismissed. You can still open Android.';
  } catch (error) {
    if (status) status.textContent = 'Installation unavailable. Try Chrome’s menu.';
  } finally { pendingInstall = null; install.hidden = true; }
});
window.addEventListener('appinstalled', () => {
  if (install) install.hidden = true;
  if (status) status.textContent = 'Newman installed.';
});
if (matchMedia('(display-mode: fullscreen)').matches || matchMedia('(display-mode: standalone)').matches) {
  if (status) status.textContent = 'Running in installed app mode.';
}
if ('serviceWorker' in navigator && window.isSecureContext) {
  navigator.serviceWorker.register('/newman-sw.js').then(() => {
    if (workerStatus) workerStatus.textContent = 'Service worker registered.';
  }).catch(err => {
    if (workerStatus) workerStatus.textContent = 'Service worker registration failed: ' + err.message;
    console.warn('Newman service worker:',err);
  });
}
""")
(root/"newman-sw.js").write_text("""// Deliberately never cache credentials, authenticated pages, or remote display data.
self.addEventListener('install', event => event.waitUntil(self.skipWaiting()));
self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));
self.addEventListener('fetch', event => {
  if (event.request.mode !== 'navigate' || event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin || !['/','/vnc.html','/index.html'].includes(url.pathname)) return;
  event.respondWith(fetch(event.request).catch(() => new Response(
    '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Newman Android</title><style>body{font:18px system-ui;background:#080d15;color:#e1edf5;padding:32px}a{color:#91dded}</style><h1>Newman Android</h1><p>The network or cloud handset is unavailable. Reconnect to the internet and wake your Codespace if it has stopped.</p><a href="/vnc.html?autoconnect=true&amp;resize=scale&amp;clip=false&amp;quality=6&amp;compression=2">Reconnect</a>',
    {status:503,headers:{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store'}})));
});
""")
print("PWA built:",root)
