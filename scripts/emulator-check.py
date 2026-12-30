#!/usr/bin/env python3
"""Shows on a running emulator that Organic Maps follows the position that the deck hands over.

    scripts/emulator-check.py <deck-debug.apk> <organicmaps-web-release.apk> <folder for pictures and logs>

The debug build replays its drive through Istanbul. What counts is what Organic Maps itself says on the page of "My Position",
as Android can have a position that never gets there. The emulator's own GPS is in California, so it cannot pass for ours.

At the end it takes `map.png`, the map with the two buttons of the deck, which is also in the README.
"""
import csv
import math
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

DECK = "app.btgpsdeck.deck"
MAPS = "app.organicmaps.web"
DRIVE = Path(__file__).parent.parent / "deck/src/debug/assets/drive.csv"

# The position on the page can be some seconds old, and the drive is at most 80 km/h fast.
NEAR_M = 200
# Far enough apart that a map which stands still cannot pass.
MOVED_M = 100
# Android 10 can only read the screen while the numbers on it rest: at the red light and in the tunnel, 1 km apart. The drive
# takes 200 s and starts over, so both come by in this time.
FOLLOW_S = 300


def adb(*arguments):
    return subprocess.run(["adb", *arguments], capture_output=True, timeout=180, check=False).stdout


def shell(command):
    return adb("shell", command).decode(errors="replace").strip()


def install(apk):
    subprocess.run(["adb", "install", "-r", apk], timeout=300, check=True)


def nodes():
    """What is on the screen, as one dictionary per view. Empty while it moves too much to be read."""
    shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
    try:
        return [node.attrib for node in ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node")]
    except ET.ParseError:
        return []


def find(**wanted):
    """The first node whose attributes match, with `resource_id` for `resource-id`."""
    for node in nodes():
        if all(re.search(pattern, node.get(name.replace("_", "-"), "")) for name, pattern in wanted.items()):
            return node
    return None


def tap(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")


def wait_for(what, seconds, look):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        found = look()
        if found:
            print(f"{what}: yes", flush=True)
            return found
        time.sleep(2)
    raise SystemExit(f"{what}: NOT within {seconds} s")


def metres(a, b):
    north = math.radians(a[0] - b[0]) * 6_371_000
    east = math.radians(a[1] - b[1]) * 6_371_000 * math.cos(math.radians(a[0]))
    return math.hypot(north, east)


def middle_is_free():
    names = [node.get("resource-id", "") for node in nodes()]
    return any("my_position" in name for name in names) and not any("downloader" in name for name in names)


def position_in_maps():
    """Opens the page of the own position. While no page is open, that is in the middle of the map."""
    screen = nodes()
    page = [node for node in screen if node.get("resource-id", "").endswith("tv__place_latlon")]
    if not page:
        if any("my_position" in node.get("resource-id", "") for node in screen):
            width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1])
            shell(f"input tap {width // 2} {height // 2}")
        return None
    if not any(node.get("text") == "My Position" for node in screen):
        print("  missed it and hit another place", flush=True)
        shell("input keyevent BACK")
        return None
    numbers = re.findall(r"-?\d+\.\d+", page[0].get("text"))
    return (float(numbers[0]), float(numbers[1])) if len(numbers) == 2 else None


def picture(file):
    file.write_bytes(adb("exec-out", "screencap", "-p"))


def check(deck_apk, maps_apk, folder):
    api = int(shell("getprop ro.build.version.sdk"))
    google = "com.google.android.gms" in shell("pm list packages com.google.android.gms")
    # As large as on the MatePad T8.
    shell("wm density 240; settings put secure immersive_mode_confirmations confirmed")
    # Early afternoon in Istanbul, so that the picture is by day whenever this runs.
    shell("settings put global auto_time 0; su 0 date $(date -u +%m%d)1120")
    install(deck_apk)
    install(maps_apk)
    version = re.search(r"versionName=(\S+)", shell(f"dumpsys package {MAPS}"))
    print(f"API {api}, Google services: {google}, Organic Maps {version and version[1]}", flush=True)

    # What the setup of the deck asks for.
    shell(f"appops set {DECK} android:mock_location allow; cmd deviceidle whitelist +{DECK}")
    if api >= 31:
        shell(f"pm grant {DECK} android.permission.BLUETOOTH_CONNECT")
    if api >= 33:
        shell(f"pm grant {DECK} android.permission.POST_NOTIFICATIONS")
    for precision in ("FINE", "COARSE"):
        shell(f"pm grant {MAPS} android.permission.ACCESS_{precision}_LOCATION")

    shell(f"am start -n {DECK}/.replay.ReplayActivity")
    wait_for("the deck is live", 60, lambda: find(text="^Live$"))
    tap(wait_for("the deck has its map button", 10, lambda: find(text="^Map$")))
    tap(wait_for("Organic Maps asks for the map of the world", 60, lambda: find(resource_id="btn_download_resources")))
    wait_for("Organic Maps shows a map", 180, lambda: find(resource_id="my_position"))
    # It then loads the region by itself, and covers the middle of the map until that is done.
    wait_for("the region is there", 240, middle_is_free)

    with DRIVE.open() as lines:
        drive = [(float(row[1]), float(row[2])) for row in csv.reader(lines) if len(row) > 2 and row[0].isdigit()]
    seen = []

    def follows():
        position = position_in_maps()
        if position is None:
            return False
        away = min(metres(position, point) for point in drive)
        print(f"  Organic Maps is at {position}, {away:.0f} m from the drive", flush=True)
        if away > NEAR_M:
            return False
        seen.append(position)
        return metres(seen[0], position) > MOVED_M

    wait_for("Organic Maps follows the drive", FOLLOW_S, follows)

    # Only now, as the buttons are over the map and could be hit above. The deck looks for the permission when it is left.
    shell(f"appops set {DECK} SYSTEM_ALERT_WINDOW allow; am start -n {DECK}/.MainActivity")
    tap(wait_for("the deck has its map button again", 60, lambda: find(text="^Map$")))
    wait_for("the two buttons are over the map", 30, lambda: "Buttons over the map" in shell("dumpsys window windows"))
    # Closes the page of the position, and then the map follows the car again.
    if find(resource_id="tv__place_latlon"):
        shell("input keyevent BACK")
    tap(wait_for("the map is free again", 60, lambda: find(resource_id="my_position")))
    time.sleep(8)
    picture(folder / "map.png")


def main():
    deck_apk, maps_apk, folder = sys.argv[1:]
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    try:
        check(deck_apk, maps_apk, folder)
    finally:
        picture(folder / "screen.png")
        (folder / "screen.xml").write_bytes(adb("exec-out", "cat", "/sdcard/ui.xml"))
        (folder / "location.txt").write_bytes(adb("shell", "dumpsys location"))
        (folder / "logcat.txt").write_bytes(adb("logcat", "-d"))


if __name__ == "__main__":
    main()
