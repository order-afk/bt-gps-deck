#!/usr/bin/env python3
"""Shows on a running emulator that Organic Maps follows the position that the deck hands over.

    scripts/emulator-check.py <deck-debug.apk> <organicmaps-web-release.apk> <folder for pictures and logs>

The debug build replays its drive through Istanbul. What counts is what Organic Maps itself says on the page of "My Position",
as Android can have a position that never gets there. The emulator's own GPS is in California, so it cannot pass for ours.

At the end it takes `map.png`, the map with the two buttons of the deck, which is also in the README.
"""
import csv
import http.server
import json
import math
import re
import socketserver
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from xml.sax.saxutils import escape

DECK = "app.btgpsdeck.deck"
MAPS = "app.organicmaps.web"
RADIO = "app.btgpsdeck.radio"
DRIVE = Path(__file__).parent.parent / "deck/src/debug/assets/drive.csv"

# The position on the page can be some seconds old, and the drive is at most 80 km/h fast.
NEAR_M = 200
# Far enough apart that a map which stands still cannot pass.
MOVED_M = 100
# Android 10 can only read the screen while the numbers on it rest: at the red light and in the tunnel, 1 km apart. The drive
# takes 200 s and starts over, so both come by in this time.
FOLLOW_S = 300
# Silent MPEG-1 Layer III frame: 128 kbit/s, 44.1 kHz, 417 bytes for 26 ms.
SILENT_MP3_FRAME = b"\xff\xfb\x90\x00" + b"\x00" * 413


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


def map_buttons_frame():
    """The pixel rectangle of the two overlay buttons, from WindowManager, as uiautomator may skip overlays on API 29."""
    windows = shell("dumpsys window windows")
    start = windows.find("Buttons over the map")
    if start < 0:
        return None
    block = windows[start:]
    next_window = block.find("Window #", 1)
    if next_window > 0:
        block = block[:next_window]
    for match in re.finditer(r"(?:\bmFrame|\bframe)=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", block):
        left, top, right, bottom = map(int, match.groups())
        if right > left and bottom > top:
            return (left, top, right, bottom)
    return None


class FakeRadioServer:
    """Streams endless silent MP3 frames on localhost so :radio can play without internet."""

    def __init__(self):
        self.lock = threading.Lock()
        self.requests = []
        self.open_paths = []
        self.stop_event = threading.Event()
        parent = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                agent = self.headers.get("User-Agent", "")
                with parent.lock:
                    parent.requests.append((self.path, agent))
                    parent.open_paths.append(self.path)
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", "audio/mpeg")
                    self.send_header("Connection", "close")
                    self.end_headers()
                    # Send enough frames at once for ExoPlayer to fill its initial buffer right away.
                    for i in range(400):
                        if parent.stop_event.is_set():
                            return
                        self.wfile.write(SILENT_MP3_FRAME)
                    self.wfile.flush()
                    while not parent.stop_event.is_set():
                        self.wfile.write(SILENT_MP3_FRAME)
                        self.wfile.flush()
                        time.sleep(0.026)
                except OSError:
                    pass
                finally:
                    with parent.lock:
                        if self.path in parent.open_paths:
                            parent.open_paths.remove(self.path)

            def log_message(self, format, *args):
                pass

        class ThreadedServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
            daemon_threads = True
            allow_reuse_address = True

        self.server = ThreadedServer(("127.0.0.1", 0), Handler)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self):
        self.thread.start()
        subprocess.run(["adb", "reverse", f"tcp:{self.port}", f"tcp:{self.port}"], timeout=30, check=True)
        return self

    def __exit__(self, *exc):
        self.stop_event.set()
        self.server.shutdown()
        self.server.server_close()
        subprocess.run(["adb", "reverse", "--remove", f"tcp:{self.port}"], timeout=30, check=False)

    def count(self, path):
        with self.lock:
            return sum(1 for seen, _ in self.requests if seen == path)

    def open_count(self, path=None):
        with self.lock:
            return sum(1 for seen in self.open_paths if path is None or seen == path)


def write_fake_stations(port):
    stations = [
        {"id": "fake-1", "name": "Fake One", "url": f"http://127.0.0.1:{port}/one", "bitrate": 128, "hls": False},
        {"id": "fake-2", "name": "Fake Two", "url": f"http://127.0.0.1:{port}/two", "bitrate": 128, "hls": False},
    ]
    prefs = (
        "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
        "<map>\n"
        f'    <string name="favorites">{escape(json.dumps(stations))}</string>\n'
        "</map>\n"
    )
    shell(f"am force-stop {RADIO}")
    subprocess.run(
        ["adb", "shell", f"run-as {RADIO} sh -c 'mkdir -p shared_prefs && cat > shared_prefs/stations.xml'"],
        input=prefs.encode(),
        timeout=30,
        check=True,
    )


def radio_has_focus():
    audio = shell("dumpsys audio")
    start = audio.find("Audio Focus stack entries")
    section = audio[start:start + 2500] if start >= 0 else audio
    for line in section.splitlines():
        if RADIO in line and "GAIN" in line:
            print(f"  audio focus: {line.strip()}", flush=True)
            return True
    return False


def check_radio(radio_apk, folder):
    """Checks :deck and :radio together without notification access, against a local fake MP3 stream."""
    install(radio_apk)
    # Tap the Home button over the map to return to the deck.
    frame = wait_for("the overlay buttons have bounds", 20, map_buttons_frame)
    left, top, right, bottom = frame
    print(f"  overlay frame: {frame}", flush=True)
    shell(f"input tap {left + (right - left) // 4} {(top + bottom) // 2}")
    tap(wait_for("back on the deck home screen", 45, lambda: find(text="^All$")))
    tap(wait_for("the deck found its own radio without setup", 45, lambda: find(text="^Radio$")))
    wait_for("the deck shows the starter stations", 45, lambda: find(text="^TRT FM$"))

    with FakeRadioServer() as server:
        tap(wait_for("back to home before loading fake stations", 30, lambda: find(text="^Home$")))
        write_fake_stations(server.port)
        tap(wait_for("open All again", 30, lambda: find(text="^All$")))
        tap(wait_for("open Radio again", 30, lambda: find(text="^Radio$")))
        one = wait_for("the deck shows the fake stations", 45, lambda: find(text="^Fake One$"))
        wait_for("the second fake station is there", 15, lambda: find(text="^Fake Two$"))
        tap(one)

        wait_for("radio requested Fake One stream", 30, lambda: server.count("/one") >= 1)
        wait_for("deck shows Pause for Fake One", 45, lambda: find(text="^Pause$"))
        wait_for("radio holds audio focus", 30, radio_has_focus)
        (folder / "radio_audio.txt").write_bytes(adb("shell", "dumpsys audio"))
        with server.lock:
            agent = next((ua for path, ua in server.requests if path == "/one"), "")
        if "BtGpsRadio/" not in agent:
            raise SystemExit(f"unexpected radio User-Agent: {agent!r}")

        # Next button switches to Fake Two and closes Fake One.
        tap(wait_for("Next button on radio screen", 30, lambda: find(text="^Next$")))
        wait_for("radio requested Fake Two stream", 30, lambda: server.count("/two") >= 1)
        wait_for("Fake One stream closed", 20, lambda: server.open_count("/one") == 0)

        # Pause closes the stream immediately; Play opens a new live connection.
        tap(wait_for("Pause button on radio screen", 30, lambda: find(text="^Pause$")))
        wait_for("deck shows Play after pause", 45, lambda: find(text="^Play$"))
        wait_for("all radio streams closed on pause", 20, lambda: server.open_count() == 0)

        before_play = server.count("/two")
        tap(wait_for("Play button on radio screen", 30, lambda: find(text="^Play$")))
        wait_for("radio opened a new connection on Play", 30, lambda: server.count("/two") > before_play)
        wait_for("deck shows Pause again", 45, lambda: find(text="^Pause$"))

        # Home screen card now belongs to the radio, and the overlay button over the map pauses and resumes it.
        tap(wait_for("Home button on radio screen", 30, lambda: find(text="^Home$")))
        wait_for("home screen card shows Fake Two", 45, lambda: find(text="^Fake Two$"))
        tap(wait_for("Map button on home screen", 30, lambda: find(text="^Map$")))
        frame = wait_for("overlay buttons back over the map", 30, map_buttons_frame)
        left, top, right, bottom = frame
        knob_x, knob_y = left + 3 * (right - left) // 4, (top + bottom) // 2
        time.sleep(3)
        shell(f"input tap {knob_x} {knob_y}")
        wait_for("overlay button paused radio", 30, lambda: server.open_count() == 0)

        before_overlay_play = server.count("/two")
        shell(f"input tap {knob_x} {knob_y}")
        wait_for("overlay button resumed radio", 30, lambda: server.count("/two") > before_overlay_play)
        wait_for("radio holds audio focus after overlay resume", 30, radio_has_focus)

        # Pause cleanly before exiting.
        shell(f"input tap {knob_x} {knob_y}")
        wait_for("radio paused at end of check", 30, lambda: server.open_count() == 0)


def check(deck_apk, maps_apk, folder, radio_apk=None):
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

    if radio_apk:
        check_radio(radio_apk, folder)


def main():
    deck_apk, maps_apk, folder, *rest = sys.argv[1:]
    radio_apk = rest[0] if rest else None
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    try:
        check(deck_apk, maps_apk, folder, radio_apk)
    finally:
        picture(folder / "screen.png")
        (folder / "screen.xml").write_bytes(adb("exec-out", "cat", "/sdcard/ui.xml"))
        (folder / "location.txt").write_bytes(adb("shell", "dumpsys location"))
        (folder / "audio.txt").write_bytes(adb("shell", "dumpsys audio"))
        (folder / "media_session.txt").write_bytes(adb("shell", "dumpsys media_session"))
        (folder / "deck_events.txt").write_bytes(adb("shell", f"run-as {DECK} cat files/events.txt"))
        if radio_apk:
            (folder / "radio_events.txt").write_bytes(adb("shell", f"run-as {RADIO} cat files/events.txt"))
        (folder / "logcat.txt").write_bytes(adb("logcat", "-d"))


if __name__ == "__main__":
    main()
