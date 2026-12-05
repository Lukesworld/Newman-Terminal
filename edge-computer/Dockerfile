FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends \
    python3 qemu-system-x86 qemu-utils seabios ca-certificates restic nftables util-linux && rm -rf /var/lib/apt/lists/*
COPY --chmod=0555 vm.py /usr/local/bin/newman-vm
COPY --chmod=0555 guest-egress.sh /usr/local/bin/newman-egress
COPY --chmod=0444 guest-egress.nft /usr/local/share/newman/guest-egress.nft
RUN chmod 0755 /usr/local/share/newman
ENTRYPOINT ["python3", "/usr/local/bin/newman-vm"]
