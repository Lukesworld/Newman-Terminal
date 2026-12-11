#!/usr/bin/env python3
"""Create an installable, same-origin noVNC web app from the installed client."""
import json, pathlib, re, shutil, struct, sys, zlib, math
root = pathlib.Path(sys.argv[1]).expanduser()
src = pathlib.Path("/usr/share/novnc")
assert (src / "vnc.html").is_file(), "Missing noVNC installation"
root.mkdir(parents=True, exist_ok=True)
shutil.copytree(src, root, symlinks=False, dirs_exist_ok=True)
url = "/vnc.html?autoconnect=true&resize=scale&quality=6&compression=2&show_dot=false&reconnect=false"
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
html=html.replace("</head>",'''<link rel="manifest" href="/newman.webmanifest">
<meta name="theme-color" content="#080d15">
<link rel="apple-touch-icon" href="/newman-192.png">
<script defer src="/newman-pwa.js"></script>
</head>''',1)
(root/"vnc.html").write_text(html)
(root/"index.html").write_text('<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Newman Android</title><meta http-equiv="refresh" content="0;url='+url.replace("&","&amp;")+'"><a href="'+url.replace("&","&amp;")+'">Open Newman Android</a>')
(root/"newman-pwa.js").write_text("""// Keep upstream noVNC controls, including the mobile keyboard and password prompt.
if ('serviceWorker' in navigator && window.isSecureContext) {
  navigator.serviceWorker.register('/newman-sw.js').catch(err => console.warn('Newman service worker:',err));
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
    '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Newman Android</title><style>body{font:18px system-ui;background:#080d15;color:#e1edf5;padding:32px}a{color:#91dded}</style><h1>Newman Android</h1><p>The network or cloud handset is unavailable. Reconnect to the internet and wake your Codespace if it has stopped.</p><a href="/vnc.html?autoconnect=true&amp;resize=scale&amp;quality=6&amp;compression=2">Reconnect</a>',
    {status:503,headers:{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store'}})));
});
""")
print("PWA built:",root)
