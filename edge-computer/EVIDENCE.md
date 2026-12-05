# Architecture and acceptance evidence

## Transport choice

Apache Guacamole 1.6.0 supplies browser touchpad and direct-touch modes, keyboard controls and a clipboard panel. It uses a WebSocket through Cloudflare Tunnel, with Guacamole's HTTP transport available as a fallback. Guacd uses the existing QEMU graphical console privately, so an imported guest can be observed before its desktop services start. RDP remains a follow-up candidate if clipboard fidelity or frame handling needs improvement. It requires a guest service, has a larger migration surface for Puppy, and cannot show BIOS or a failed boot. [Guacamole mobile controls](https://guacamole.apache.org/doc/gug/using-guacamole.html) · [Guacamole protocol support](https://guacamole.apache.org/doc/gug/configuring-guacamole.html)

Selkies (including LinuxServer Webtop's container desktop) can supply a video-oriented client and a WebSocket transport. Capturing a QEMU desktop requires an additional host graphical target or guest integration. Software encoding competes with TCG when hardware encoding is unavailable. WebRTC would also need a separate reachable media path or TURN when direct connectivity fails. Measure actual touchscreen and latency behavior before adopting it. [Selkies design](https://github.com/selkies-project/selkies/blob/main/docs/design.md) · [LinuxServer Webtop](https://docs.linuxserver.io/images/docker-webtop/)

v86 offers browser-local x86 emulation, but its CPU support does not establish parity with the x86-64 Puppy guest. Moving emulation to a browser worker still puts CPU and memory demand on the Android device. IndexedDB, OPFS and service workers can store disposable preferences, cached files and shell assets subject to quota and eviction. This implementation keeps guest state on disk and stores encrypted recovery snapshots off-host. A Worker or Durable Object adds a second control plane for a single VM, and Workers' 128 MB memory limit rules out this VM workload. A private R2 bucket is an optional S3-compatible backup target. [v86 CPU support](https://github.com/copy/v86) · [Browser storage and eviction](https://developer.mozilla.org/en-US/docs/Web/API/Storage_API/Storage_quotas_and_eviction_criteria) · [Cloudflare Workers limits](https://developers.cloudflare.com/workers/platform/limits/)

## Local observations

Tests used a disposable public BookwormPup64 10.0.11 ISO and an empty guest disk. No prior disk or live account credentials were used.

- ISO SHA-256 matched `3c30936bf1090cb8b006838ac91f6c57d32ff4743abf24d01e138ff815efc147`.
- QEMU 7.2 selected TCG on a runner without `/dev/kvm`. QMP reported exactly `4294967296` bytes and two vCPUs. The guest reached its 1280×800 graphical Quick Setup desktop.
- A direct SIGTERM to QEMU returned QEMU exit code 0. The supervisor recorded the exit as unclean because no guest poweroff was observed, retained the marker, and ran its QCOW2 check on the next start. A separate synthetic Q35 guest issued an ACPI poweroff. The supervisor observed it, exited successfully and cleared the unclean marker.
- Cloudflared 2026.10.7 accepted the generated ingress configuration and matched an alternate hostname to HTTP 404. This checks rule syntax and routing without a live tunnel.
- The recovery drill wrote a known 4 KiB pattern to a sparse QCOW2, created a restic snapshot, restored and verified it, compared the entire QCOW2 byte-for-byte, and checked that a second restore refused to overwrite the copy.
- Guacamole denied incorrect credentials and sent guest display frames over the authenticated WebSocket. Five local runs at a requested viewport of 390×844 measured 35–195 ms to the first frame, with an 81 ms median. This includes the loopback relay used to reach the private container and excludes Cloudflare, internet latency and the login request.
- Chromium with a 390×844 mobile viewport and touch emulation displayed the guest canvas about one second after login. A left-edge swipe opened the menu and exposed the clipboard panel. Full clipboard round-trips and touch response on physical Android remain unverified.
- The stock Guacamole image exhausted the runner's Docker storage twice. The integrated replacement packages the upstream checksum-pinned Guacamole WAR and Tomcat binaries with a headless JRE and no default web apps. The Guacamole protocol and client remain upstream.

## Reproduce and extend the measurements

Run `bash tests/recovery.sh IMAGE` against the built VM or maintenance image. Run `docker compose exec vm python3 /usr/local/bin/newman-vm status` to report guest RAM, vCPU count, run state and selected acceleration. For a local WebSocket check, run `node tests/smoke.mjs http://PRIVATE_DESKTOP_IP:8080/guacamole/ "$EDGE_PRIVATE/user-mapping.xml"` from a host with Docker bridge access. The smoke test reports time from WebSocket initiation to the first received frame after origin login. Keep the test network private.

On the target Codespace and Android device, record guest desktop boot time, p50/p95 first-frame and touch-to-visible-response latency, reconnect after backgrounding, clipboard round-trips in both directions, and CPU/RAM and transfer use during the same interactive workload. For recovery acceptance, verify an off-host snapshot in a fresh state directory and boot it. Hosted access also needs a valid identity check, denial for anonymous and wrong-audience requests, and confirmation of zero GitHub forwarded ports.

The original SIGTERM incident requires the previous host's time-correlated process, container and Codespaces records. The supervisor records subsequent termination signals, ACPI outcome and unclean exits, which can be compared with Docker OOM state and Codespaces lifecycle events.
