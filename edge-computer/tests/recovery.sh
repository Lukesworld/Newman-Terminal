#!/usr/bin/env bash
# Run against a built edge-computer VM or maintenance image.
set -euo pipefail
image=${1:?Supply the Docker image built from edge-computer/Dockerfile}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work"/{state,recovery,repository}
umask 077
python3 -c 'import secrets; print(secrets.token_urlsafe(32))' > "$work/password"

run() {
    local state=$1
    shift
    docker run --rm --network none --user "$(id -u):$(id -g)" \
        -e RESTIC_REPOSITORY=/repository -e RESTIC_PASSWORD_FILE=/password \
        -e RESTIC_CACHE_DIR=/tmp/restic-cache \
        -v "$work/$state:/state" -v "$work/repository:/repository" \
        -v "$work/password:/password:ro" "$@"
}

run state "$image" init
run state --entrypoint qemu-io "$image" -f qcow2 -c 'write -P 0xa5 65536 4096' /state/guest.qcow2
run state --entrypoint restic "$image" init
run state "$image" backup
snapshot=$(run state --entrypoint restic "$image" snapshots --json |
    python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["id"])')
run recovery "$image" restore "$snapshot"
run recovery --entrypoint qemu-io "$image" -f qcow2 -c 'read -P 0xa5 65536 4096' /state/guest.qcow2
cmp "$work/state/guest.qcow2" "$work/recovery/guest.qcow2"
if run recovery "$image" restore "$snapshot"; then
    echo 'Restore unexpectedly accepted an existing guest disk' >&2
    exit 1
fi
echo 'Encrypted backup, byte-for-byte recovery and overwrite refusal passed.'
