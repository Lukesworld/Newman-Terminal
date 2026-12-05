# Newman Edge Computer

Run BookwormPup64 on GitHub Codespaces with **4 GiB RAM**, two vCPUs, a private Apache Guacamole desktop, and an outbound named Cloudflare Tunnel. The stack publishes no host ports. QEMU and guacd share a private VNC listener. The Cloudflare connector validates the Access application JWT, and Guacamole independently requires its generated origin password.

## Start from a Codespace

Open the `edge-computer/development` branch in an existing or operator-authorized x86-64 Codespace. Select the **Newman Edge Computer** devcontainer configuration for Docker and Python tooling, or use an existing Codespace with Docker Compose 2.30+, Python 3.11+, curl, and an 8 GiB or larger machine. Export the stopped original disk to durable storage before rebuilding an existing Codespace, especially if it lives outside `/workspaces`. Keep the Codespace within its quota and active development lifecycle.

Provide these settings once, preferably as Codespaces secrets. Restart the Codespace after adding secrets so they are injected.

| Setting | Value |
| --- | --- |
| `NEWMAN_HOSTNAME` | DNS hostname routed to a locally managed named Cloudflare Tunnel |
| `NEWMAN_ACCESS_TEAM` | Access team slug, without `.cloudflareaccess.com` |
| `NEWMAN_ACCESS_AUD` | Audience tag of the Access self-hosted application for that hostname |
| `NEWMAN_TUNNEL_CREDENTIALS` | Raw JSON from the named tunnel's scoped credential file |

Create the Access policy for the intended identities, enable MFA at the identity provider, and avoid bypass policies. Use the tunnel-specific JSON rather than an account certificate. Cloudflared needs outbound TCP 7844, HTTPS and DNS. The installer checks connector registration and requires the public URL to redirect an anonymous request to the configured team's Access sign-in page. If the public check fails, it stops the connector.

Start from the repository root with one command. The optional first-run argument selects the disk:

```sh
# Copy the original, stopped standalone disk into managed storage on the first run.
python3 edge-computer/start.py --import /workspaces/path/to/stopped-guest.qcow2
```

The source is mounted read-only. The importer copies its active QCOW2 view and validates it before publishing the new working disk. Source snapshots and the original disk stay in the source. Add `--reference-iso` if the source uses Puppy's BookwormPup64 10.0.11 live ISO and a save folder. For a new guest only, use `--fresh` to download and verify the reference ISO and create a 16 GiB sparse QCOW2. A new live guest needs a save folder or disk installation to persist desktop changes. Attached media boots first on every guest reboot. Remove it while stopped if you have installed Puppy on the disk and want the disk to boot directly.

After the first install, run `python3 edge-computer/start.py` to start the existing disk. The installer prints the desktop URL and where to read the generated password. Keep the `newman` password in your password manager. The default Codespaces state directory is `/workspaces/.newman-edge`, outside the Git checkout and retained across rebuilds. A deleted Codespace still requires an off-host backup. Existing installs can point `NEWMAN_HOME` at an operator-owned state directory with the same `state`, `media`, and `private` layout. Keep configuration and credentials outside the checkout.

## Android and guest internet

After Cloudflare sign-in, use the independent Guacamole login. On Android, swipe right from the left edge for the touchscreen or touchpad control, keyboard and clipboard. For guest clipboard integration, Puppy needs the SPICE agent and daemon in the X session. Verify both directions in a guest text editor.

Guest IPv4 internet access is enabled by default when using the installer. The VM's private network namespace blocks private, local, link-local, reserved and cloud metadata destinations before launching QEMU as the regular user with no capabilities. QEMU uses public DNS resolvers, and only guacd's separate UID can open the VNC and guacd loopback ports. Guest TCP and UDP to public IPv4 addresses are allowed. Private network services and IPv6 are outside this mode. For an isolated diagnostic boot, add `--restricted` to the startup command. A kernel unable to install the firewall fails closed.

The base Compose configuration defaults to TCG on Codespaces. The optional `compose.kvm.yaml` supports an accessible Linux KVM device for manual deployments. The internet configuration intentionally clears supplemental groups and capabilities. The Codespace installer uses TCG.

## Stop, recover and back up

Save work in Puppy and run `python3 edge-computer/start.py --stop`. This stops the connector and requests an ACPI shutdown. Save a new live session in Puppy before stopping, since its save prompt may require interaction. Run `python3 edge-computer/start.py --status` to see the local service state.

Unexpected QEMU exits and QMP stalls can trigger up to three retries after 2, 5, and 10 seconds within the same container. Each retry checks the unclean disk under the original exclusive lock. An intentional guest poweroff or host stop suppresses retries. If recovery exhausts its budget or the disk check fails, inspect the persistent `lifecycle.log` and `qemu.log` before starting again. Codespaces suspension and deletion remain governed by GitHub.

For an independent recovery point, use restic with a private off-host repository. Save provider settings and `RESTIC_REPOSITORY` in `private/restic.env`, and put a separate encryption password in `private/restic-password`. Protect both with mode 0600 and keep the password off-host. For an existing private S3-compatible bucket, use scoped bucket credentials. With the guest stopped, run these from `edge-computer`:

```sh
export EDGE_UID=$(id -u) EDGE_GID=$(id -g)
export EDGE_STATE=/workspaces/.newman-edge/state
export EDGE_MEDIA=/workspaces/.newman-edge/media
export EDGE_PRIVATE=/workspaces/.newman-edge/private
docker compose run --rm --no-deps --entrypoint restic maintenance init  # One time
docker compose run --rm --no-deps maintenance backup
docker compose run --rm --no-deps --entrypoint restic maintenance snapshots --tag newman-edge
```

Restore a specific snapshot into an empty working directory. The installer can then start the restored disk with that directory set as `EDGE_STATE`. Keep the previous disk and stop its VM before booting the restored copy.

```sh
install -d -m 700 /workspaces/.newman-edge/recovery
EDGE_STATE=/workspaces/.newman-edge/recovery docker compose run --rm --no-deps maintenance restore SNAPSHOT_ID
```

See [test evidence](EVIDENCE.md) for local measurements and the remaining hosted acceptance checks.
