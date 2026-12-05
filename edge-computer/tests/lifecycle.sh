#!/usr/bin/env bash
# Exercise real QEMU exits, disk locking, backoff, and read-only import.
set -euo pipefail
image=${1:?Supply the VM image}
work=$(mktemp -d)
name="newman-lifecycle-${work##*.}"
trap 'docker rm -f "$name" >/dev/null 2>&1 || true; rm -rf -- "$work"' EXIT
mkdir "$work/state"
flags=(--network none --user "$(id -u):$(id -g)" -v "$work/state:/state")

start() { docker run -d --name "$name" "${flags[@]}" "$image" >/dev/null; }
wait_ready() {
    for _ in $(seq 1 40); do
        if docker exec "$name" python3 /usr/local/bin/newman-vm health; then return; fi
        sleep .5
    done
    return 1
}

docker run --rm "${flags[@]}" "$image" init
start
for attempt in 1 2 3 4; do
    wait_ready
    if [ "$attempt" = 1 ] && docker run --rm "${flags[@]}" "$image" backup; then
        echo "Unexpected concurrent disk access" >&2
        exit 1
    fi
    docker exec "$name" python3 -c '
from pathlib import Path
import os, signal
pid, = (int(path.parent.name) for path in Path("/proc").glob("[0-9]*/comm")
        if path.read_text().startswith("qemu-system"))
os.kill(pid, signal.SIGTERM)
'
    for _ in $(seq 1 30); do
        if [ "$(grep -c 'without observed guest poweroff' "$work/state/lifecycle.log")" -eq "$attempt" ]; then break; fi
        sleep .2
    done
done
test "$(timeout 20 docker wait "$name")" = 1
test -e "$work/state/unclean"
test "$(grep -c 'launching QEMU' "$work/state/lifecycle.log")" = 4
test "$(grep -c 'checking QCOW2 metadata' "$work/state/lifecycle.log")" = 3
grep 'automatic recovery exhausted' "$work/state/lifecycle.log"
docker rm "$name" >/dev/null

# This boot sector performs the ACPI S5 I/O write in the Q35 guest.
python3 - "$work/boot.img" <<'PY'
from sys import argv
with open(argv[1], "wb") as disk:
    code = bytes.fromhex("ba0406 b80020 ef fa f4 ebfc")
    disk.write(code.ljust(510, b"\0") + b"\x55\xaa")
    disk.truncate(16 * 1024 * 1024)
PY
docker run --rm "${flags[@]}" -v "$work:/test" --entrypoint qemu-img \
    "$image" convert -f raw -O qcow2 /test/boot.img /test/source.qcow2
mv "$work/state" "$work/crash-state"
mkdir "$work/state"
sha256sum "$work/source.qcow2" > "$work/source.sha"
docker run --rm "${flags[@]}" -v "$work/source.qcow2:/import/source.qcow2:ro" "$image" import
for _ in 1 2; do
    start
    test "$(timeout 20 docker wait "$name")" = 0
    test ! -e "$work/state/unclean"
    docker rm "$name" >/dev/null
done
test "$(grep -c 'guest poweroff observed' "$work/state/lifecycle.log")" = 2
sha256sum -c "$work/source.sha"
