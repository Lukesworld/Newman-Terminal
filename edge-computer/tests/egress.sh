#!/usr/bin/env bash
# Test the firewall with isolated fixtures. The public address is local to this test bridge.
set -euo pipefail
image=${1:?Supply the VM image}
suffix=$(date +%s)-$$
probe="newman-probe-$suffix"
fixture="newman-fixture-$suffix"
public="newman-public-$suffix"
private="newman-private-$suffix"
cleanup() {
    docker rm -f "$probe" "$fixture" >/dev/null 2>&1 || true
    docker network rm "$public" "$private" >/dev/null 2>&1 || true
}
trap cleanup EXIT
docker network create --internal --subnet 11.254.200.0/24 "$public" >/dev/null
docker network create --internal --subnet 192.168.203.0/24 "$private" >/dev/null
docker run -d --name "$fixture" --network "$public" --ip 11.254.200.20 \
    busybox:1.37 sh -c 'mkdir /site; echo newman-ok > /site/index.html; exec httpd -f -p 8081 -h /site' >/dev/null
docker network connect --ip 192.168.203.20 "$private" "$fixture"
docker run -d --name "$probe" --network "$public" --cap-drop ALL \
    --cap-add NET_ADMIN --cap-add SETUID --cap-add SETGID --cap-add SETPCAP \
    --entrypoint sh "$image" -c 'exec python3 -m http.server --bind 127.0.0.1 5900' >/dev/null
docker network connect "$private" "$probe"

# Establish that both fixture paths and the loopback listener work before filtering.
docker exec -i "$probe" python3 - <<'PY'
import socket
for address, port in [("11.254.200.20", 8081), ("192.168.203.20", 8081), ("127.0.0.1", 5900)]:
    with socket.create_connection((address, port), timeout=3):
        pass
PY
docker exec "$probe" nft -f /usr/local/share/newman/guest-egress.nft
docker exec -i "$probe" setpriv --reuid 1000 --regid 1000 --clear-groups \
    --bounding-set=-all --no-new-privs python3 - <<'PY'
import errno
import http.client
import socket
connection = http.client.HTTPConnection("11.254.200.20", 8081, timeout=3)
connection.request("GET", "/")
assert connection.getresponse().read() == b"newman-ok\n"
for address, port in [("192.168.203.20", 8081), ("127.0.0.1", 5900),
                      ("169.254.169.254", 80), ("168.63.129.16", 80)]:
    try:
        sock = socket.create_connection((address, port), timeout=1)
    except TimeoutError:
        continue
    except OSError as error:
        if address in {"169.254.169.254", "168.63.129.16"} and error.errno == errno.ENETUNREACH:
            continue
        raise
    sock.close()
    raise AssertionError(f"Reached blocked endpoint {address}:{port}")
print("Allowed the public fixture and denied private, metadata and console traffic.")
PY
docker exec "$probe" setpriv --reuid 65534 --regid 65534 --clear-groups \
    --bounding-set=-all --no-new-privs python3 -c \
    'import socket; socket.create_connection(("127.0.0.1", 5900), timeout=3).close()'
