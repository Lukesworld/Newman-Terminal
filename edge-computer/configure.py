"""Generate a private origin login and an identity-gated named tunnel config."""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import tempfile
import uuid
from xml.etree import ElementTree


def configure_tunnel(private, hostname, team, audience, tunnel):
    if not re.fullmatch(r"[a-z0-9-]+(?:\.[a-z0-9-]+)+", hostname):
        raise ValueError("Supply an exact lowercase public hostname")
    if not re.fullmatch(r"[a-z0-9-]+", team):
        raise ValueError("Supply the Access team slug without its domain")
    if not re.fullmatch(r"[a-f0-9]{64}", audience):
        raise ValueError("Supply the application's 64-character AUD tag")
    config = {
        "tunnel": str(uuid.UUID(str(tunnel))),
        "credentials-file": "/private/tunnel.json",
        "protocol": "http2",
        "ingress": [
            {
                "hostname": hostname,
                "service": "http://desktop:8080",
                "originRequest": {
                    "access": {"required": True, "teamName": team, "audTag": [audience]}
                },
            },
            {"service": "http_status:404"},
        ],
    }
    write_private_json(private / "cloudflared.yml", config)


def write_private_json(path, data):
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, prefix=".newman-", delete=False) as stream:
        staging = Path(stream.name)
        try:
            json.dump(data, stream, indent=2)
            stream.flush()
            os.fsync(stream.fileno())
            os.replace(staging, path)
        finally:
            staging.unlink(missing_ok=True)


def ensure_login(private):
    path = private / "user-mapping.xml"
    if path.is_file():
        return
    mapping = ElementTree.Element("user-mapping")
    authorize = ElementTree.SubElement(mapping, "authorize", {
        "username": "newman", "password": secrets.token_urlsafe(32)
    })
    connection = ElementTree.SubElement(authorize, "connection", {"name": "Newman Edge Desktop"})
    ElementTree.SubElement(connection, "protocol").text = "vnc"
    for name, value in (("hostname", "127.0.0.1"), ("port", "5900")):
        ElementTree.SubElement(connection, "param", {"name": name}).text = value
    with tempfile.NamedTemporaryFile(dir=private, prefix=".login-", delete=False) as stream:
        staging = Path(stream.name)
        try:
            ElementTree.ElementTree(mapping).write(stream, encoding="utf-8", xml_declaration=True)
            stream.flush()
            os.fsync(stream.fileno())
            os.link(staging, path)
        finally:
            staging.unlink(missing_ok=True)


def make_private_dir(private):
    repository = Path(__file__).resolve().parents[1]
    if private.resolve().is_relative_to(repository):
        raise ValueError("Store credentials outside the Git checkout")
    private.mkdir(mode=0o700, parents=True, exist_ok=True)
    if private.stat().st_uid != os.getuid() or private.stat().st_mode & 0o077:
        raise ValueError(f"Expected an operator-owned directory with mode 0700: {private}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("private_dir", type=Path)
    parser.add_argument("hostname")
    parser.add_argument("team", help="Cloudflare Access team slug")
    parser.add_argument("audience", help="Access application's AUD tag")
    parser.add_argument("tunnel", type=uuid.UUID)
    args = parser.parse_args()
    os.umask(0o077)
    try:
        private = args.private_dir.resolve()
        make_private_dir(private)
        if os.path.lexists(private / "cloudflared.yml"):
            raise ValueError("Existing tunnel configuration detected")
        configure_tunnel(private, args.hostname, args.team, args.audience, args.tunnel)
        ensure_login(private)
    except (ValueError, OSError) as error:
        parser.error(str(error))
    print(f"Private configuration written to {private}")


if __name__ == "__main__":
    main()
