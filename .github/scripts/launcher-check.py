"""Capture only the disposable API 35 release smoke fixtures."""
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", "-e", *map(str, args)], timeout=30)


def shell(*args):
    return adb("shell", *args).decode().strip()


if (os.getenv("GITHUB_ACTIONS") != "true" or shell("getprop", "ro.kernel.qemu") != "1"
        or shell("getprop", "ro.build.version.sdk") != "35"):
    sys.exit("Requires disposable Android 15 CI emulator")

phase = sys.argv[1]
assert phase in ("clean", "upgrade")
folder = Path("launcher-evidence") / phase
folder.mkdir(parents=True, exist_ok=True)
package = "com.shawkikjoha.finora"
launcher = shell("cmd", "package", "resolve-activity", "--brief", "-a",
                 "android.intent.action.MAIN", "-c", "android.intent.category.HOME").splitlines()[-1]
if phase == "upgrade":
    shell("wm", "size", "1080x2160")
    shell("wm", "density", "480")
    time.sleep(4)
width, height = map(int, shell("wm", "size").split()[-1].split("x"))
metadata = f"{phase} {launcher} {width}x{height} {shell('wm', 'density')} API 35"
print("Launcher QA", metadata, flush=True)
(folder / "device.txt").write_text(metadata + "\n" + shell("getprop", "ro.build.fingerprint") + "\n")


def key(name):
    shell("input", "keyevent", "KEYCODE_" + name)
    time.sleep(1)


def capture(name):
    data = adb("exec-out", "screencap", "-p")
    assert data.startswith(b"\x89PNG")
    (folder / (name + ".png")).write_bytes(data)
    print("Launcher QA", phase, name, len(data), flush=True)


def find_wallet():
    path = "/data/local/tmp/finora-launcher.xml"
    for attempt in range(3):
        shell("rm", "-f", path)
        shell("uiautomator", "dump", path)
        try:
            nodes = ET.fromstring(adb("exec-out", "cat", path))
        except (ET.ParseError, subprocess.CalledProcessError):
            continue
        for node in nodes.iter("node"):
            if node.get("text") == "Finora" and node.get("package") == launcher.split("/")[0]:
                x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                return (x + right) // 2, (y + bottom) // 2
        time.sleep(.5)
    return None


def drawer():
    key("HOME")
    shell("input", "swipe", width // 2, height * 4 // 5, width // 2, height // 6, 350)
    time.sleep(1)
    pos = find_wallet()
    if not pos:
        capture("missing-drawer-icon")
        raise AssertionError("Finora unavailable in all apps")
    return pos



def themed():
    # Use the public wallpaper settings UI. Some system images omit this control.
    shell("am", "start", "-W", "-a", "android.settings.WALLPAPER_SETTINGS")
    path = "/data/local/tmp/finora-style.xml"
    visited = set()
    for step in range(7):
        time.sleep(1)
        shell("rm", "-f", path)
        shell("uiautomator", "dump", path)
        nodes = list(ET.fromstring(adb("exec-out", "cat", path)).iter("node"))
        labels = [(n.get("text") or n.get("content-desc") or "").lower() for n in nodes]
        print("Launcher QA settings", [s for s in labels if s][:17], flush=True)
        controls = ["home screen", "themed icons", "wallpaper & style", "wallpaper and style"]
        target = next((s for s in controls if s not in visited and s in labels), None)
        if not target:
            shell("input", "swipe", width//2, height*4//5, width//2, height//3, 400)
            continue
        visited.add(target)
        node = nodes[labels.index(target)]
        x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        shell("input", "tap", (x + right)//2, (y + bottom)//2)
        if target == "themed icons":
            time.sleep(2)
            capture("style")
            key("HOME")
            for mode, theme in [("no", "light"), ("yes", "dark")]:
                shell("cmd", "uimode", "night", mode)
                time.sleep(3)
                assert find_wallet()
                capture(theme + "-themed")
            return
    capture("style-unavailable")
    print("Launcher QA themed control unavailable", flush=True)


try:
    for mode, theme in [("no", "light"), ("yes", "dark")]:
        shell("cmd", "uimode", "night", mode)
        time.sleep(2)
        key("HOME")
        if not find_wallet():
            x, y = drawer()
            shell("input", "draganddrop", x, y, width // 2, height // 3, 1400)
            time.sleep(2)
            key("HOME")
        home = find_wallet()
        capture(theme + "-home")
        x, y = drawer()
        capture(theme + "-drawer")
        shell("input", "tap", x, y)
        time.sleep(3)
        assert any(package in line and "mCurrentFocus" in line for line in shell("dumpsys", "window").splitlines())
        key("APP_SWITCH")
        time.sleep(1)
        capture(theme + "-recents")
        key("HOME")
        assert home, "Home shortcut was not placed"
    if phase == "upgrade":
        themed()
finally:
    if phase == "upgrade":
        shell("wm", "density", "reset")
        shell("wm", "size", "reset")
        key("HOME")
    shell("cmd", "uimode", "night", "no")
