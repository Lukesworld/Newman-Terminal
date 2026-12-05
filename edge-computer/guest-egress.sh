#!/bin/sh
# This initializer runs only in the VM container's private network namespace.
set -eu
for id in "${EDGE_UID:-}" "${EDGE_GID:-}"; do
    case "$id" in
        ''|*[!0-9]*) exit 2 ;;
    esac
done
if [ "$EDGE_UID" -eq 0 ] || [ "$EDGE_UID" -eq 65534 ]; then
    echo 'Internet mode needs a non-root operator UID distinct from guacd (65534).' >&2
    exit 2
fi
nft -f /usr/local/share/newman/guest-egress.nft
exec setpriv --reuid "$EDGE_UID" --regid "$EDGE_GID" --clear-groups \
    --bounding-set=-all --inh-caps=-all --ambient-caps=-all --no-new-privs \
    python3 /usr/local/bin/newman-vm "$@"
