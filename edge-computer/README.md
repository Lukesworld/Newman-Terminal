# Newman Edge Computer

This isolated stack runs BookwormPup64 in QEMU with **4 GiB RAM, two vCPUs and a 16 GiB sparse QCOW2 disk** for new guests. Apache Guacamole provides the Android browser console. Cloudflared connects to a named Cloudflare Tunnel over outbound HTTP/2. Compose publishes no ports. The VM's VNC socket listens on loopback inside the namespace it shares with guacd. QEMU's restricted guest NIC blocks access to the host and external networks.

## Prepare a Codespace

Use an x86-64 Codespace with at least 8 GiB host RAM, Docker Engine and Docker Compose v2.30 or newer. Use the Codespace during active development. Expect idle stops and eventual deletion. Check the machine's allowance and available disk space before starting. If the build network intercepts TLS, supply its trusted CA as the optional BuildKit secret `build_ca` when building `Dockerfile.desktop`. The image verifies the Apache release checksums.

From this directory, set these in your terminal. Keep the paths and private files outside the checkout.

```sh
export EDGE_UID=$(id -u) EDGE_GID=$(id -g)
export EDGE_STATE="$HOME/newman-edge/state"
export EDGE_MEDIA="$HOME/newman-edge/media"
export EDGE_PRIVATE="$HOME/newman-edge/private"
install -d -m 700 "$EDGE_STATE" "$EDGE_MEDIA" "$EDGE_PRIVATE"
```

For an existing guest, obtain a copy of its **stopped** standalone QCOW2 disk and place it at `$EDGE_STATE/guest.qcow2`. Use a fresh state directory for the copy. Preserve the original and attach the same boot media the guest used previously, if any. The runner refuses QCOW2 backing files and external data files.

For a new guest, download [BookwormPup64 10.0.11](https://distro.ibiblio.org/puppylinux/puppy-bookwormpup/BookwormPup64/10.0.11/) to `$EDGE_MEDIA/boot.iso` and verify its SHA-256 against the release checksum. Then run:

```sh
docker compose build vm maintenance
docker compose run --rm --no-deps vm init
```

On first boot, use Puppy's partition and installation tools to install to the guest disk or create a save folder on it. An empty disk does not retain a live desktop's changes. Keep the ISO attached for a live installation with a save folder. For a bootable disk installation, stop the VM, remove the ISO from the media directory, and restart.

## Configure access and start

Create or reuse a **locally managed named Tunnel** and a Cloudflare Access self-hosted application for its exact hostname. Allow only intended users, require your identity provider's MFA, and avoid Access bypass policies. Route the hostname to the tunnel with Cloudflare DNS. Supply the tunnel-specific JSON credential as `$EDGE_PRIVATE/tunnel.json` with mode 0600. The account-wide Cloudflare certificate is needed only when administering the tunnel and should stay off the compute host.

```sh
python3 configure.py "$EDGE_PRIVATE" DESKTOP_HOSTNAME TEAM_SLUG APP_AUD TUNNEL_UUID
docker compose --profile remote up -d --build --wait --wait-timeout 120
docker compose --profile remote ps
```

Open `https://DESKTOP_HOSTNAME/guacamole/`. After Cloudflare Access, sign in as `newman` with the generated password in the private `user-mapping.xml`. Save it in your password manager. Guacamole provides independent authentication if desktop traffic reaches the container from the host. Cloudflared verifies the Access JWT and application audience before proxying the request. The generated ingress matches one hostname and returns 404 for others. Keep GitHub port forwarding disabled for this stack.

On Android, swipe right from the left edge to open Guacamole's menu. From there, select touchscreen or touchpad mode, open the keyboard or enter text, and use the clipboard panel when browser clipboard permissions are unavailable. For QEMU console clipboard integration, Puppy's X session needs a running SPICE guest agent and daemon. Test both directions in a guest text editor. Guacamole's clipboard panel alone does not establish that the guest bridge works.

The base Compose file uses TCG when KVM is unavailable. If the host exposes `/dev/kvm`, run with both files and set the device group, using the same file list for subsequent commands:

```sh
export EDGE_KVM_GID=$(stat -c '%g' /dev/kvm)
docker compose -f compose.yaml -f compose.kvm.yaml --profile remote up -d --wait
```

The VM verifies that it can open the device and query the KVM API before selecting it. Check `$EDGE_STATE/lifecycle.log` to see which accelerator ran.

## Stop, recover and back up

Save work and shut down from Puppy when possible. Then run `docker compose --profile remote stop`. On SIGTERM the supervisor requests guest ACPI shutdown and allows 85 seconds before escalating. It records the result and keeps an unclean marker after a forced exit. The next boot checks QCOW2 metadata and stops if the check fails. Reconnect or explicitly restart the stack after diagnosing a failure.

`lifecycle.log` and `qemu.log` persist beside the disk. To investigate a stop, compare their UTC timestamps with `docker compose --profile remote logs --timestamps`, `docker inspect` exit status and OOM state, Docker events and the Codespaces lifecycle. A signal or exit code alone cannot identify the sender. Back up before attempting filesystem repair. Rotate the disk-side logs while the VM is stopped if they grow.

Use a separate restic repository for encrypted recovery outside Codespaces. For example, use an existing private S3-compatible bucket and bucket-scoped credentials. Set `RESTIC_REPOSITORY` and the storage provider's environment variables in `$EDGE_PRIVATE/restic.env` with mode 0600. Keep the independent encryption password in `$EDGE_PRIVATE/restic-password` with mode 0600 and in an off-host password manager. Initialize the repository once and back up after each session where guest data changes.

```sh
docker compose run --rm --no-deps --entrypoint restic maintenance init
docker compose --profile remote stop
docker compose run --rm --no-deps maintenance backup
docker compose run --rm --no-deps --entrypoint restic maintenance snapshots --tag newman-edge
```

The backup takes an exclusive disk lock and validates the QCOW2 before upload. The running disk lives in `EDGE_STATE`. The most recent successful off-host backup is the recovery point if the Codespace is lost. Account for disk growth, snapshot retention, upload operations and provider costs. Move the public boot ISO separately or download it again. Keep tunnel credentials and private configuration in your secret store.

Restore to a **new** empty directory. The command verifies the restored contents and QCOW2 before making it available, and refuses to overwrite an existing disk. After a successful restore, stop the original guest before starting the restored copy.

```sh
export RECOVERY_STATE="$HOME/newman-edge/recovery"
install -d -m 700 "$RECOVERY_STATE"
EDGE_STATE="$RECOVERY_STATE" docker compose run --rm --no-deps maintenance restore SNAPSHOT_ID
```

Run periodic restore drills on a separate state directory and boot the restored image. Check that files created before the backup open successfully. Run `restic check --read-data` against the encrypted repository when bandwidth and storage policy permit.
