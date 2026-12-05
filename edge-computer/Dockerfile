FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends \
    python3 qemu-system-x86 qemu-utils seabios ca-certificates restic && rm -rf /var/lib/apt/lists/*
COPY --chmod=0555 vm.py /usr/local/bin/newman-vm
ENTRYPOINT ["python3", "/usr/local/bin/newman-vm"]
