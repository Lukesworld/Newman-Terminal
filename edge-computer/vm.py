"""Single-guest supervisor. VM lifecycle and disk maintenance share one lock."""
import fcntl
import json
import os
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time

STATE = Path(os.environ.get("EDGE_VM_STATE", "/state"))
DISK = "guest.qcow2"
ISO = Path("/media/boot.iso")
LAST_STOP = STATE / "unclean"
QMP = Path("/tmp/newman-qmp.sock")


def record(message):
    stamp = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    line = f"{stamp} {message}"
    print(line, flush=True)
    with (STATE / "lifecycle.log").open("a") as log:
        log.write(line + "\n")


def monitor(command, arguments=None):
    with socket.socket(socket.AF_UNIX) as connection:
        connection.settimeout(2)
        connection.connect(str(QMP))
        with connection.makefile("rwb") as stream:
            greeting = json.loads(stream.readline())
            if "QMP" not in greeting:
                raise RuntimeError("Invalid QMP greeting")
            for request in ("qmp_capabilities", command):
                message = {"execute": request}
                if request == command and arguments:
                    message["arguments"] = arguments
                stream.write(json.dumps(message).encode() + b"\n")
                stream.flush()
                while True:
                    reply = json.loads(stream.readline())
                    if "error" in reply:
                        raise RuntimeError(str(reply["error"]))
                    if "return" in reply:
                        break
            return reply["return"]


def image_info(path):
    output = subprocess.check_output(
        ["qemu-img", "info", "--output=json", "-f", "qcow2", os.fspath(path)]
    )
    info = json.loads(output)
    if "backing-filename" in info or info.get("format-specific", {}).get("data", {}).get("data-file"):
        raise RuntimeError("Disk must be a standalone QCOW2 image")
    return info


def qemu_arguments(accel):
    command = [
        "qemu-system-x86_64", "-machine", "q35", "-accel", accel,
        "-cpu", "host" if accel == "kvm" else "max", "-m", "4096",
        "-smp", "2", "-no-shutdown", "-display", "none", "-vnc", "127.0.0.1:0",
        "-qmp", f"unix:{QMP},server=on,wait=off",
        "-drive", f"file={STATE / DISK},if=ide,format=qcow2",
        "-device", "qemu-xhci", "-device", "usb-tablet",
        "-device", "virtio-serial-pci",
        "-chardev", "qemu-vdagent,id=clipboard,clipboard=on",
        "-device", "virtserialport,chardev=clipboard,name=com.redhat.spice.0",
        "-nic", "user,model=e1000,ipv6=off,restrict="
        + ("off" if os.environ.get("EDGE_INTERNET") == "1" else "on"),
    ]
    if ISO.is_file():
        command += ["-cdrom", str(ISO), "-boot", "order=d"]
    return command


def choose_accelerator():
    requested = os.environ.get("EDGE_ACCEL", "auto")
    if requested not in {"auto", "tcg", "kvm"}:
        raise RuntimeError("EDGE_ACCEL must be auto, tcg or kvm")
    if requested == "tcg":
        return requested
    try:
        descriptor = os.open("/dev/kvm", os.O_RDWR)
        try:
            if fcntl.ioctl(descriptor, 0xAE00, 0) == 12:
                return "kvm"
        finally:
            os.close(descriptor)
    except OSError as error:
        if requested == "kvm":
            raise RuntimeError("KVM was requested but is inaccessible") from error
    if requested == "kvm":
        raise RuntimeError("Unexpected KVM API version")
    return "tcg"


def guest_powered_off():
    try:
        return monitor("query-status")["status"] == "shutdown"
    except (OSError, ValueError, RuntimeError):
        return False


def finish_clean_shutdown(guest):
    # -no-shutdown preserves the guest's terminal run state until we observe it.
    monitor("quit")
    guest.wait(timeout=8)
    record(f"guest poweroff observed; qemu_status={guest.returncode}")
    return guest.returncode == 0


def shutdown(guest, stop_signal):
    record(f"shutdown requested by signal={stop_signal}; sender is not available")
    try:
        monitor("system_powerdown")
        deadline = time.monotonic() + 85
        while guest.poll() is None and time.monotonic() < deadline:
            if guest_powered_off():
                return finish_clean_shutdown(guest)
            time.sleep(0.5)
    except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
        record(f"ACPI shutdown did not complete: {error}")
    if guest.poll() is None:
        guest.terminate()
        try:
            guest.wait(timeout=8)
        except subprocess.TimeoutExpired:
            guest.kill()
            guest.wait()
    record(f"forced or failed shutdown; qemu_status={guest.returncode}")
    return False


def mark_unclean():
    LAST_STOP.touch()
    with LAST_STOP.open("rb") as marker:
        os.fsync(marker.fileno())
    sync_state()


def run_attempt(accel, requested_stop):
    QMP.unlink(missing_ok=True)
    mark_unclean()
    record(f"launching QEMU accel={accel} ram_mib=4096 vcpus=2")
    with (STATE / "qemu.log").open("ab") as error_log:
        guest = subprocess.Popen(qemu_arguments(accel), stdout=error_log, stderr=error_log)
        try:
            missed_checks = 0
            startup_deadline = time.monotonic() + 30
            while guest.poll() is None:
                if requested_stop():
                    return shutdown(guest, requested_stop())
                try:
                    status = monitor("query-status")["status"]
                    missed_checks = 0
                    if status == "shutdown":
                        return finish_clean_shutdown(guest)
                except (OSError, ValueError, RuntimeError) as error:
                    missed_checks += 1
                    if missed_checks >= 4 and time.monotonic() >= startup_deadline:
                        record(f"QMP stopped responding: {error}")
                        return False
                time.sleep(0.5)
            if guest.returncode < 0:
                record(f"QEMU terminated by signal={-guest.returncode}; sender is not available")
            else:
                record(f"QEMU exited status={guest.returncode} without observed guest poweroff")
            return False
        finally:
            if guest.poll() is None:
                guest.kill()
                guest.wait()


RECOVERY_DELAYS = (2, 5, 10)


def run_guest():
    accel = choose_accelerator()
    stop_signal = None

    def request_stop(number, _frame):
        nonlocal stop_signal
        stop_signal = stop_signal or number

    signal.signal(signal.SIGTERM, request_stop)
    signal.signal(signal.SIGINT, request_stop)
    for attempt in range(len(RECOVERY_DELAYS) + 1):
        if stop_signal:
            return 0
        if LAST_STOP.exists():
            record("previous guest exit was unclean; checking QCOW2 metadata")
            check_disk(STATE / DISK)
        else:
            image_info(STATE / DISK)
        if stop_signal:
            return 0
        try:
            clean = run_attempt(accel, lambda: stop_signal)
        except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
            record(f"QEMU attempt failed: {error}")
            clean = False
        if clean:
            LAST_STOP.unlink()
            sync_state()
            return 0
        if stop_signal:
            record("host stop requested; automatic restart suppressed")
            return 0
        if attempt == len(RECOVERY_DELAYS):
            record("automatic recovery exhausted; operator restart required")
            return 1
        delay = RECOVERY_DELAYS[attempt]
        record(f"automatic recovery {attempt + 1}/{len(RECOVERY_DELAYS)} in {delay}s")
        deadline = time.monotonic() + delay
        while not stop_signal and time.monotonic() < deadline:
            time.sleep(0.2)
        if stop_signal:
            record("host stop requested during backoff; automatic restart suppressed")
            return 0
    return 1


def check_disk(disk):
    image_info(disk)
    subprocess.run(["qemu-img", "check", "-f", "qcow2", str(disk)], check=True)


def install_disk(source=None):
    disk = STATE / DISK
    if os.path.lexists(disk):
        raise RuntimeError("Guest disk already exists")
    with tempfile.TemporaryDirectory(prefix=".install-", dir=STATE) as staging:
        image = Path(staging) / DISK
        if source is None:
            subprocess.run(["qemu-img", "create", "-f", "qcow2", str(image), "16G"], check=True)
        else:
            image_info(source)
            measurement = subprocess.check_output(
                ["qemu-img", "measure", "--output=json", "-f", "qcow2",
                 "-O", "qcow2", str(source)]
            )
            if json.loads(measurement)["required"] > shutil.disk_usage(STATE).free:
                raise RuntimeError("Insufficient space to copy the source disk")
            subprocess.run(["qemu-img", "convert", "-f", "qcow2", "-O", "qcow2",
                            str(source), str(image)], check=True)
        check_disk(image)
        with image.open("rb") as stream:
            os.fsync(stream.fileno())
        os.link(image, disk)
        sync_state()


def restic(*arguments):
    subprocess.run(["restic", *arguments], check=True)


def backup():
    if LAST_STOP.exists():
        raise RuntimeError("Boot and cleanly shut down the guest before backing up")
    check_disk(STATE / DISK)
    logs = [STATE / name for name in ("lifecycle.log", "qemu.log")]
    restic("backup", "--tag", "newman-edge", str(STATE / DISK),
           *(str(log) for log in logs if log.is_file()))
    record("backup completed")


def restore(snapshot):
    if os.path.lexists(STATE / DISK) or LAST_STOP.exists():
        raise RuntimeError("Restore requires a new state directory")
    if len(snapshot) not in range(8, 65) or any(c not in "0123456789abcdef" for c in snapshot):
        raise RuntimeError("Supply an explicit restic snapshot ID")
    with tempfile.TemporaryDirectory(prefix=".restore-", dir=STATE) as staging:
        restic("restore", snapshot, "--target", staging, "--verify",
               "--include", str(STATE / DISK))
        restored = Path(staging) / STATE.relative_to("/") / DISK
        check_disk(restored)
        with restored.open("rb") as disk:
            os.fsync(disk.fileno())
        os.link(restored, STATE / DISK)
        sync_state()
    record("verified snapshot restored")


def sync_state():
    directory = os.open(STATE, os.O_DIRECTORY)
    try:
        os.fsync(directory)
    finally:
        os.close(directory)


def main():
    os.umask(0o077)
    action = sys.argv[1] if len(sys.argv) > 1 else "run"
    if action == "health":
        return 0 if monitor("query-status")["running"] else 1
    if action == "status":
        print(json.dumps({
            "guest": monitor("query-status"),
            "memory_bytes": monitor("query-memory-size-summary")["base-memory"],
            "vcpus": len(monitor("query-cpus-fast")),
            "kvm": monitor("query-kvm")["enabled"],
        }))
        return 0
    with (STATE / "owner.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if action in {"init", "import"}:
            install_disk(Path("/import/source.qcow2") if action == "import" else None)
            return 0
        if action == "run":
            return run_guest()
        if action == "backup":
            backup()
            return 0
        if action == "restore" and len(sys.argv) == 3:
            restore(sys.argv[2])
            return 0
        raise RuntimeError(f"Unknown action or missing argument: {action}")


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as error:
        if len(sys.argv) > 1 and sys.argv[1] == "health":
            sys.exit(1)
        record(f"operation failed: {error}")
        sys.exit(1)
