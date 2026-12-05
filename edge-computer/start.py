#!/usr/bin/env python3
"""Install and start a private Newman Edge stack from inside a Codespace."""
import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
from urllib.parse import urlparse
from urllib.request import urlopen
import uuid

from configure import configure_tunnel, ensure_login, make_private_dir, write_private_json

ROOT = Path(__file__).resolve().parent
ISO_NAME = "BookwormPup64_10.0.11.iso"
ISO_URL = "https://distro.ibiblio.org/puppylinux/puppy-bookwormpup/BookwormPup64/10.0.11/" + ISO_NAME
ISO_SHA256 = "3c30936bf1090cb8b006838ac91f6c57d32ff4743abf24d01e138ff815efc147"
GIB = 1024 ** 3
SECRET = "NEWMAN_TUNNEL_CREDENTIALS"


def command(*arguments, **options):
    return subprocess.run(arguments, cwd=ROOT, check=True, **options)


def check_host(state, new_disk):
    version = command("docker", "compose", "version", "--short", capture_output=True, text=True).stdout
    match = re.match(r"v?(\d+)\.(\d+)", version)
    if not match or tuple(map(int, match.groups())) < (2, 30):
        raise ValueError("Docker Compose v2.30 or newer is required")
    engine = command("docker", "info", "--format", "{{json .}}", capture_output=True, text=True)
    info = json.loads(engine.stdout)
    if info["OSType"] != "linux" or info["Architecture"] not in {"x86_64", "amd64"}:
        raise ValueError("Use a Linux x86-64 Docker engine")
    if info["MemTotal"] < 7 * GIB:
        raise ValueError("Use a Codespaces machine with at least 8 GiB advertised RAM")
    root = Path(info["DockerRootDir"])
    locations = {state}
    if root.is_dir():
        locations.add(root)
    required = 5 if new_disk else 2
    for location in locations:
        if shutil.disk_usage(location).free < required * GIB:
            raise ValueError(f"At least {required} GiB free space is required at {location}")


def verify_iso(path):
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != ISO_SHA256:
            raise ValueError(f"Checksum mismatch for {path}. Preserve it and move it aside.")


def ensure_media(path):
    if path.exists():
        verify_iso(path)
        return
    print(f"Downloading and verifying {ISO_NAME}", flush=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, prefix=".boot-", delete=False) as stream:
        staging = Path(stream.name)
        try:
            with urlopen(ISO_URL, timeout=60) as source:
                shutil.copyfileobj(source, stream)
            stream.flush()
            os.fsync(stream.fileno())
            verify_iso(staging)
            os.link(staging, path)
        finally:
            staging.unlink(missing_ok=True)


def install_tunnel(private):
    supplied = os.environ.get(SECRET)
    path = private / "tunnel.json"
    if supplied:
        credential = json.loads(supplied)
    elif path.is_file():
        credential = json.loads(path.read_text())
    else:
        raise ValueError(f"Set {SECRET} to the scoped named tunnel JSON")
    try:
        tunnel = uuid.UUID(credential["TunnelID"])
        if not credential["AccountTag"] or not credential["TunnelSecret"]:
            raise ValueError
    except (KeyError, TypeError, ValueError, AttributeError) as error:
        raise ValueError("The named tunnel credential is missing required JSON fields") from error

    config_path = private / "cloudflared.yml"
    if config_path.is_file():
        existing = json.loads(config_path.read_text())
        rule = existing["ingress"][0]
        fallback = (rule["hostname"], rule["originRequest"]["access"]["teamName"],
                    rule["originRequest"]["access"]["audTag"][0])
    else:
        fallback = ("", "", "")
    keys = ("NEWMAN_HOSTNAME", "NEWMAN_ACCESS_TEAM", "NEWMAN_ACCESS_AUD")
    hostname, team, audience = [os.environ.get(key, value) for key, value in zip(keys, fallback)]
    if not all((hostname, team, audience)):
        raise ValueError("Set NEWMAN_HOSTNAME, NEWMAN_ACCESS_TEAM and NEWMAN_ACCESS_AUD")
    configure_tunnel(private, hostname, team, audience, tunnel)
    if supplied:
        write_private_json(path, credential)
    return hostname, team


def wait_tunnel(compose):
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        probe = subprocess.run(
            (*compose, "exec", "-T", "desktop", "wget", "-Y", "off", "-T", "3",
             "-q", "-O", "/dev/null", "http://tunnel:2000/ready"),
            cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        if probe.returncode == 0:
            return
        time.sleep(2)
    raise RuntimeError("The connector did not register within 60 seconds. Check tunnel logs and outbound TCP 7844.")


def verify_public_access(hostname, team):
    # Check the unauthenticated public route without following the login redirect.
    result = command("curl", "-sS", "--max-time", "15", "-o", "/dev/null", "-w",
                     "%{http_code} %{redirect_url}", f"https://{hostname}/guacamole/",
                     capture_output=True, text=True)
    status, _, redirect = result.stdout.strip().partition(" ")
    login = urlparse(redirect)
    if (status in {"301", "302", "303", "307", "308"} and login.scheme == "https"
            and login.hostname == f"{team}.cloudflareaccess.com"
            and login.path.startswith("/cdn-cgi/access/login")):
        return
    raise RuntimeError(f"Public route did not require Cloudflare Access (HTTP {status}). Check DNS and the Access application.")


def storage_paths(home):
    state = Path(os.environ.get("EDGE_STATE", home / "state")).resolve()
    media = Path(os.environ.get("EDGE_MEDIA", home / "media")).resolve()
    private = Path(os.environ.get("EDGE_PRIVATE", home / "private")).resolve()
    return state, media, private


def compose_command(args, home):
    state, media, private = storage_paths(home)
    os.environ.update(EDGE_UID=str(os.getuid()), EDGE_GID=str(os.getgid()),
                      EDGE_STATE=str(state), EDGE_MEDIA=str(media), EDGE_PRIVATE=str(private))
    os.environ.pop(SECRET, None)
    compose = ["docker", "compose", "-f", "compose.yaml"]
    if not args.restricted:
        compose += ["-f", "compose.internet.yaml"]
    return [*compose, "--profile", "remote"]


def install(args, home):
    state, media, private = storage_paths(home)
    for directory in (state, media, private):
        make_private_dir(directory)

    disk = state / "guest.qcow2"
    import_path = args.import_disk.resolve(strict=True) if args.import_disk else None
    if import_path and not import_path.is_file():
        raise ValueError("The import source must be a stopped standalone QCOW2 file")
    if os.path.lexists(disk) and not disk.is_file():
        raise ValueError("The guest disk path already exists and is not a regular file")
    if disk.exists() and (args.fresh or import_path):
        raise ValueError("There is already a guest disk. Start it without --fresh or --import.")
    if not disk.exists() and not (args.fresh or import_path):
        raise ValueError("No guest disk. Supply --import /path/to/stopped.qcow2 or choose --fresh for an empty guest.")

    check_host(state, not disk.exists())
    hostname, team = install_tunnel(private)
    ensure_login(private)
    if args.fresh or args.reference_iso:
        ensure_media(media / "boot.iso")
    compose = compose_command(args, home)
    command(*compose, "config", "--quiet")
    command(*compose, "build", "vm", "desktop", "maintenance")
    if import_path:
        command(*compose, "run", "--rm", "--no-deps", "--volume",
                f"{import_path}:/import/source.qcow2:ro", "vm", "import")
    elif args.fresh:
        command(*compose, "run", "--rm", "--no-deps", "vm", "init")
    command(*compose, "up", "-d", "--wait", "--wait-timeout", "120", "vm", "guacd", "desktop")
    command(*compose, "up", "-d", "--no-deps", "--force-recreate", "tunnel")
    wait_tunnel(compose)
    try:
        verify_public_access(hostname, team)
    except (RuntimeError, subprocess.CalledProcessError):
        command(*compose, "stop", "tunnel")
        raise
    print(f"Desktop: https://{hostname}/guacamole/\nOrigin sign-in: newman, password in {private / 'user-mapping.xml'}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    disk = parser.add_mutually_exclusive_group()
    disk.add_argument("--import", dest="import_disk", type=Path, help="Copy a stopped standalone QCOW2")
    disk.add_argument("--stop", action="store_true", help="Stop the desktop and request clean guest shutdown")
    disk.add_argument("--status", action="store_true", help="Show local stack status")
    disk.add_argument("--fresh", action="store_true", help="Initialize a blank disk and boot the reference ISO")
    parser.add_argument("--reference-iso", action="store_true", help="Attach the verified Puppy ISO to a live/save-folder guest")
    parser.add_argument("--restricted", action="store_true", help="Disable guest internet for diagnostics")
    args = parser.parse_args()
    os.umask(0o077)
    default_home = Path("/workspaces/.newman-edge") if os.environ.get("CODESPACES") == "true" else Path.home() / "newman-edge"
    home = Path(os.environ.get("NEWMAN_HOME", default_home)).resolve()
    try:
        if os.getuid() == 0:
            raise ValueError("Run the installer as the regular Codespace user")
        make_private_dir(home)
        with (home / "install.lock").open("a") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            if args.stop or args.status:
                command(*compose_command(args, home), "stop" if args.stop else "ps")
            else:
                install(args, home)
    except (ValueError, OSError, RuntimeError, subprocess.CalledProcessError) as error:
        # Malformed credential JSON errors omit its contents.
        print(f"Newman setup failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
