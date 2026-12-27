from pathlib import Path
import os
import re
import sys
import time
import xml.etree.ElementTree as ET

from adb_shell.adb_device import AdbDeviceTcp


PACKAGE = "io.github.jnesew.prss"
ACTIVITY = f"{PACKAGE}/.MainActivity"


def connect(deadline_seconds: int = 900) -> AdbDeviceTcp:
    deadline = time.monotonic() + deadline_seconds
    port = int(os.environ.get("EMULATOR_ADB_PORT", "5555"))
    while time.monotonic() < deadline:
        device = AdbDeviceTcp("127.0.0.1", port, default_transport_timeout_s=120)
        try:
            if device.connect(rsa_keys=None, auth_timeout_s=2, read_timeout_s=120):
                return device
        except Exception:
            pass
        try:
            device.close()
        except Exception:
            pass
        time.sleep(2)
    raise TimeoutError("Emulator ADB did not become available")


def reconnect(device: AdbDeviceTcp) -> None:
    try:
        device.close()
    except Exception:
        pass
    if not device.connect(rsa_keys=None, auth_timeout_s=2, read_timeout_s=120):
        raise RuntimeError("Could not reconnect to emulator ADB")


def shell(device: AdbDeviceTcp, command: str, timeout_s: int = 60) -> str:
    last_error = None
    transport_timeout = min(300, max(30, timeout_s))
    for attempt in range(3):
        try:
            return device.shell(
                command,
                transport_timeout_s=transport_timeout,
                read_timeout_s=transport_timeout,
                timeout_s=timeout_s,
            )
        except Exception as error:
            last_error = error
            if attempt < 2:
                time.sleep(3)
                reconnect(device)
    raise last_error


def wait_for_boot(device: AdbDeviceTcp, deadline_seconds: int = 900) -> None:
    deadline = time.monotonic() + deadline_seconds
    while time.monotonic() < deadline:
        try:
            if shell(device, "getprop sys.boot_completed", timeout_s=60).strip() == "1":
                return
        except Exception:
            try:
                reconnect(device)
            except Exception:
                pass
        time.sleep(4)
    raise TimeoutError("Android did not finish booting")


def dump_tree(device: AdbDeviceTcp) -> ET.Element:
    remote = "/sdcard/window_dump.xml"
    for _ in range(3):
        shell(device, f"uiautomator dump {remote}", timeout_s=180)
        xml = shell(device, f"cat {remote}", timeout_s=90)
        start = xml.find("<?xml")
        if start >= 0:
            return ET.fromstring(xml[start:])
        time.sleep(2)
    raise RuntimeError("UI hierarchy was unavailable")


def text_coordinates(root: ET.Element, text: str) -> list[tuple[int, int]]:
    candidates = []
    for node in root.iter("node"):
        if node.attrib.get("text") != text:
            continue
        match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if match:
            left, top, right, bottom = map(int, match.groups())
            candidates.append(((top + bottom) // 2, (left + right) // 2))
    candidates.sort()
    return candidates


def non_reader_anr(root: ET.Element) -> bool:
    titles = [
        node.attrib.get("text", "")
        for node in root.iter("node")
        if node.attrib.get("resource-id") == "android:id/alertTitle"
    ]
    return any(title.endswith("isn't responding")
               and not title.startswith("PRSS") for title in titles)


def dismiss_system_anr(device: AdbDeviceTcp) -> ET.Element:
    for _ in range(5):
        root = dump_tree(device)
        waits = text_coordinates(root, "Wait")
        if not (waits and non_reader_anr(root)):
            return root
        y, x = waits[-1]
        shell(device, f"input tap {x} {y}", timeout_s=60)
        time.sleep(5)
    raise RuntimeError("System ANR dialogs did not clear")


def tap_text(device: AdbDeviceTcp, text: str, prefer_bottom: bool = False) -> None:
    for _ in range(3):
        root = dump_tree(device)
        candidates = text_coordinates(root, text)
        if candidates:
            break
        waits = text_coordinates(root, "Wait")
        if waits and non_reader_anr(root):
            y, x = waits[-1]
            shell(device, f"input tap {x} {y}", timeout_s=60)
            time.sleep(5)
            continue
        raise RuntimeError(f"Could not find UI text: {text}")
    else:
        raise RuntimeError(f"Could not find UI text after dismissing system dialog: {text}")
    y, x = candidates[-1] if prefer_bottom else candidates[0]
    shell(device, f"input tap {x} {y}", timeout_s=60)
    time.sleep(1.2)


def capture(device: AdbDeviceTcp, directory: Path, name: str) -> None:
    tree = dismiss_system_anr(device)
    image_remote = f"/sdcard/prss-{name}.png"
    shell(device, f"screencap -p {image_remote}", timeout_s=120)
    device.pull(image_remote, str(directory / f"{name}.png"), read_timeout_s=180)
    ET.ElementTree(tree).write(
        directory / f"{name}.xml", encoding="utf-8", xml_declaration=True
    )


def foreground_state(device: AdbDeviceTcp) -> str:
    return shell(
        device,
        "dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp'; "
        "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 4",
        timeout_s=180,
    ).strip()


def wait_for_foreground(device: AdbDeviceTcp, deadline_seconds: int = 180) -> str:
    deadline = time.monotonic() + deadline_seconds
    latest = ""
    while time.monotonic() < deadline:
        latest = foreground_state(device)
        if PACKAGE in latest:
            return latest
        time.sleep(3)
    return latest


def main() -> int:
    if len(sys.argv) != 3:
        raise SystemExit("usage: emulator_qa.py APK OUTPUT_DIRECTORY")
    apk = Path(sys.argv[1]).resolve()
    output = Path(sys.argv[2]).resolve()
    output.mkdir(parents=True, exist_ok=True)

    print("Connecting to emulator...", flush=True)
    device = connect()
    try:
        wait_for_boot(device)
        print("Installing APK...", flush=True)
        shell(device, "wm dismiss-keyguard", timeout_s=60)
        shell(device, "settings put global window_animation_scale 0", timeout_s=90)
        shell(device, "settings put global transition_animation_scale 0", timeout_s=90)
        shell(device, "settings put global animator_duration_scale 0", timeout_s=90)

        remote_apk = "/data/local/tmp/prss.apk"
        device.push(str(apk), remote_apk, read_timeout_s=180)
        install = shell(device, f"pm install -r {remote_apk}", timeout_s=300).strip()
        if "Success" not in install:
            raise RuntimeError(f"APK installation failed: {install}")
        shell(device, f"pm clear {PACKAGE}", timeout_s=120)
        shell(device, "logcat -c", timeout_s=120)
        launch = shell(device, f"am start -W -n {ACTIVITY}", timeout_s=240)
        (output / "launch.txt").write_text(launch + "\n", encoding="utf-8")
        if "Status: ok" not in launch and "Status: timeout" not in launch:
            raise RuntimeError(f"App launch failed: {launch}")
        time.sleep(3)

        resumed = wait_for_foreground(device)
        if PACKAGE not in resumed:
            startup_errors = shell(
                device,
                "logcat -d -v threadtime | grep -E "
                "'prss|AndroidRuntime|FATAL EXCEPTION|ActivityTaskManager' | tail -n 400",
                timeout_s=180,
            ).strip()
            (output / "startup-errors.txt").write_text(
                startup_errors + "\n", encoding="utf-8"
            )
            raise RuntimeError(f"App left foreground after launch: {resumed}")

        print("Capturing principal flows...", flush=True)
        capture(device, output, "latest-empty")
        tap_text(device, "Sources", prefer_bottom=True)
        capture(device, output, "sources-empty")
        tap_text(device, "Add")
        capture(device, output, "add-feed")
        shell(device, "input keyevent BACK", timeout_s=60)
        time.sleep(1)

        tap_text(device, "Settings", prefer_bottom=True)
        capture(device, output, "settings-light")
        tap_text(device, "System")
        tap_text(device, "Dark")
        time.sleep(2)
        capture(device, output, "settings-dark")

        resumed = wait_for_foreground(device)
        if PACKAGE not in resumed:
            raise RuntimeError(f"App was not foreground: {resumed}")
        errors = shell(
            device,
            "logcat -d -v brief AndroidRuntime:E ActivityTaskManager:E '*:S' | tail -n 160",
            timeout_s=120,
        ).strip()
        (output / "errors.txt").write_text(errors + "\n", encoding="utf-8")
        if "FATAL EXCEPTION" in errors and PACKAGE in errors:
            raise RuntimeError("App crash detected")
        print("Runtime QA passed", flush=True)
        return 0
    finally:
        device.close()


if __name__ == "__main__":
    raise SystemExit(main())
