# Newman Edge Computer — implementation handoff

The existing Newman Terminal React application is in this repository. Preserve it and develop the remote desktop in an isolated subdirectory. This branch is the designated integration branch.

## Outcomes
- Genuine Puppy Linux (BookwormPup64 10.0.11 is the existing reference), 4 GiB guest RAM, initially 2 vCPUs, 16 GiB sparse QCOW2 disk; preserve existing disk and user data. A replacement virtualization or guest configuration may be proposed on evidence, not silently substituted.
- GitHub Codespaces as the initial compute target within its permitted development use and free allowance; optional Oracle Linux host adapter. Detect actual KVM access; support TCG and measure its limitations. No assumption that KVM is available.
- Browser-first Android desktop experience. The previous noVNC interface suffered gesture and clipboard errors; QEMU also received SIGTERM independently. Diagnose both layers. noVNC may serve as a comparative reference, not the final user-facing solution. Evaluate Guacamole, Selkies-compatible capture, and other established transports; reuse mature protocol code and respect licenses.
- Outbound Cloudflare Tunnel initiated by the compute host instead of GitHub port forwarding. Use a named tunnel and authenticated access; validate identity at the gateway/origin, prevent alternate unauthenticated routes. Worker control plane where justified; no requirement to proxy all video through Workers. Never publish raw VNC/RDP or unauthenticated desktop endpoints.
- Durable authoritative guest storage, clean shutdown, recovery, bounded retries, health checks, single VM ownership, persistent logs, failure classification and tested backup/restore. Diagnose SIGTERM sender where possible; do not circumvent Codespaces lifecycle or idle limits.
- IndexedDB, OPFS, service workers, WASM and IPFS are optional research directions. Browser storage is evictable; do not publish private files to IPFS. If used for backup, encrypt data before distribution and assess retention and cost. Never commit secrets, guest disks or private data to this public repository.

## Engineering autonomy
Investigate established implementations before selecting architecture. Choose and benchmark compatible components; no requirement to write protocol engines from scratch. Implement working code, deployment configuration, automated checks and a concise start/stop/restore guide. Make routine technical decisions independently; document consequential tradeoffs. Use mock/local tests where credentials or infrastructure are unavailable. Operator supplies named tunnel/domain and scoped credentials outside Git; do not create billable resources or replace live deployments without authorization.

## References to investigate
- https://github.com/qemus/qemu
- https://github.com/selkies-project/selkies
- https://github.com/linuxserver/docker-webtop
- https://guacamole.apache.org/
- https://github.com/cloudflare/cloudflared
- https://github.com/copy/v86

Record test evidence separately from targets. The original guest and live Codespace are not accessible through a repository checkout alone; an operator-provided read-only disk/source export or authorized SSH access is required to inspect them. Do not overwrite them.
