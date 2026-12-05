"""Generate private Guacamole and Cloudflare Tunnel config without overwrites."""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import uuid
from xml.etree import ElementTree


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("private_dir", type=Path)
    parser.add_argument("hostname")
    parser.add_argument("team", help="Cloudflare Access team slug")
    parser.add_argument("audience", help="Access application's AUD tag")
    parser.add_argument("tunnel", type=uuid.UUID)
    args = parser.parse_args()
    private = args.private_dir.resolve()
    repository = Path(__file__).resolve().parents[1]
    if private.is_relative_to(repository):
        parser.error("Store credentials outside the Git checkout")
    if not re.fullmatch(r"[a-z0-9-]+(?:\.[a-z0-9-]+)+", args.hostname):
        parser.error("Supply an exact lowercase public hostname")
    if not re.fullmatch(r"[a-z0-9-]+", args.team):
        parser.error("Supply the Access team slug without its domain")
    if not re.fullmatch(r"[a-f0-9]{64}", args.audience):
        parser.error("Supply the application's 64-character AUD tag")
    paths = [private / name for name in ("cloudflared.yml", "user-mapping.xml")]
    if any(os.path.lexists(path) for path in paths):
        parser.error("Existing configuration detected. Choose a new private directory.")
    os.umask(0o077)
    private.mkdir(mode=0o700, parents=True, exist_ok=True)
    config = {
        "tunnel": str(args.tunnel),
        "credentials-file": "/private/tunnel.json",
        "protocol": "http2",
        "ingress": [
            {
                "hostname": args.hostname,
                "service": "http://desktop:8080",
                "originRequest": {
                    "access": {
                        "required": True,
                        "teamName": args.team,
                        "audTag": [args.audience],
                    }
                },
            },
            {"service": "http_status:404"},
        ],
    }
    mapping = ElementTree.Element("user-mapping")
    authorize = ElementTree.SubElement(mapping, "authorize", {
        "username": "newman", "password": secrets.token_urlsafe(32)
    })
    connection = ElementTree.SubElement(authorize, "connection", {"name": "Newman Edge Desktop"})
    ElementTree.SubElement(connection, "protocol").text = "vnc"
    for name, value in (("hostname", "127.0.0.1"), ("port", "5900")):
        ElementTree.SubElement(connection, "param", {"name": name}).text = value
    with paths[0].open("x") as stream:
        json.dump(config, stream, indent=2)
    with paths[1].open("xb") as stream:
        ElementTree.ElementTree(mapping).write(stream, encoding="utf-8", xml_declaration=True)
    print(f"Private configuration written to {private}")


if __name__ == "__main__":
    main()
