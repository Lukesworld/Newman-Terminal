"""Installer tests without Cloudflare credentials or infrastructure."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from configure import ensure_login
from start import install_tunnel, verify_public_access
from vm import qemu_arguments


class StartTests(unittest.TestCase):
    def test_named_tunnel_and_repeat_start_keep_origin_login(self):
        with tempfile.TemporaryDirectory() as directory:
            private = Path(directory)
            credential = {
                "TunnelID": "00000000-0000-4000-8000-000000000001",
                "TunnelSecret": "fixture",
                "AccountTag": "fixture",
            }
            with patch.dict(os.environ, {
                "NEWMAN_TUNNEL_CREDENTIALS": json.dumps(credential),
                "NEWMAN_HOSTNAME": "desktop.example.com",
                "NEWMAN_ACCESS_TEAM": "newman",
                "NEWMAN_ACCESS_AUD": "a" * 64,
            }, clear=True):
                self.assertEqual(install_tunnel(private), ("desktop.example.com", "newman"))
            rule, fallback = json.loads((private / "cloudflared.yml").read_text())["ingress"]
            self.assertEqual(rule["originRequest"]["access"], {
                "required": True, "teamName": "newman", "audTag": ["a" * 64],
            })
            self.assertEqual(fallback, {"service": "http_status:404"})
            self.assertEqual((private / "tunnel.json").stat().st_mode & 0o777, 0o600)

            previous_umask = os.umask(0o077)
            try:
                ensure_login(private)
                original = (private / "user-mapping.xml").read_bytes()
                with patch.dict(os.environ, {}, clear=True):
                    self.assertEqual(install_tunnel(private), ("desktop.example.com", "newman"))
                ensure_login(private)
                self.assertEqual(original, (private / "user-mapping.xml").read_bytes())
            finally:
                os.umask(previous_umask)

    def test_attached_live_iso_remains_first_after_guest_reboot(self):
        with tempfile.NamedTemporaryFile() as media, patch("vm.ISO", Path(media.name)):
            arguments = qemu_arguments("tcg")
        self.assertEqual(arguments[arguments.index("-boot") + 1], "order=d")

    def test_anonymous_route_must_redirect_to_the_expected_access_team(self):
        with patch("start.command") as curl:
            curl.return_value = subprocess.CompletedProcess([], 0, stdout=(
                "302 https://newman.cloudflareaccess.com/cdn-cgi/access/login/desktop.example.com"
            ))
            verify_public_access("desktop.example.com", "newman")
            for result in (
                "200 ",
                "302 https://other.cloudflareaccess.com/cdn-cgi/access/login/desktop.example.com",
                "302 https://desktop.example.com/guacamole/",
            ):
                curl.return_value.stdout = result
                with self.assertRaises(RuntimeError):
                    verify_public_access("desktop.example.com", "newman")


if __name__ == "__main__":
    unittest.main()
