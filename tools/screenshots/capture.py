"""Captures the README's screenshots on the emulator, with the debug build's demo recipes only.

  python -X utf8 tools/screenshots/capture.py [--out assets/readme]

What it does, on emulator-5554 (or ANDROID_SERIAL=emulator-NNNN; it refuses anything else):
  1. clears Forkbook's data, accepts the terms, finishes first run with the defaults
  2. adds the demo recipes through Settings › Advanced › Load demo data (debug builds only)
  3. in light and dark: the Library, the Add sheet, a recipe, its nutrition and cooking mode with a
     timer, cropped below the status bar and above the navigation bar
  4. writes resized WebP screens and the three-screen banner to --out

Install a debug build on the emulator first (tools/gw.sh :app:installGithubDebug with ANDROID_SERIAL set). Never
run it against a phone: it clears the app's data. The emulator should be in English (en-US). Forkcast's
tools/screenshots/capture.py is the model; the full version, with the release APK, joins in Phase 8.
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
PACKAGE = "app.forkbook"
SERIAL = os.environ.get("ANDROID_SERIAL", "emulator-5554")
if not SERIAL.startswith("emulator-"):
    sys.exit(f"Refusing {SERIAL}: this clears the app's data, so it runs on an emulator only.")
ADB = os.path.join(os.environ["ANDROID_HOME"], "platform-tools", "adb.exe" if os.name == "nt" else "adb")


def adb(*args, binary=False):
    out = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, check=True)
    return out.stdout if binary else out.stdout.decode("utf-8", "replace")


def sh(cmd):
    return adb("shell", cmd)


def nodes():
    sh("uiautomator dump /sdcard/window.xml")
    xml = adb("exec-out", "cat", "/sdcard/window.xml")
    xml = xml[xml.find("<?xml"):]
    return list(ET.fromstring(xml).iter("node")) if xml.strip() else []


def find(text=None, desc=None, timeout=8.0):
    end = time.time() + timeout
    while time.time() < end:
        for n in nodes():
            if (text is not None and n.get("text") == text) or (desc is not None and n.get("content-desc") == desc):
                return n
        time.sleep(0.5)
    return None


def tap(text=None, desc=None, timeout=8.0):
    n = find(text, desc, timeout)
    if n is None:
        raise RuntimeError(f"Not on screen: {text or desc}")
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
    time.sleep(1.2)


def swipe_up(times=1):
    for _ in range(times):
        sh("input swipe 540 1900 540 600 300")
        time.sleep(0.8)


def system_bars():
    """Status bar and navigation bar heights in pixels, from the window insets."""
    dump = sh("dumpsys window")
    top = re.findall(r"type=statusBars[^\n]*?frame=\[\d+,\d+\]\[\d+,(\d+)\]", dump)
    bottom = re.findall(r"type=navigationBars[^\n]*?frame=\[\d+,(\d+)\]\[\d+,(\d+)\]", dump)
    status = int(top[0]) if top else 0
    nav = int(bottom[0][1]) - int(bottom[0][0]) if bottom else 0
    return status, nav


def screenshot(path):
    with open(path, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def launch():
    sh(f"monkey -p {PACKAGE} -c android.intent.category.LAUNCHER 1")
    time.sleep(3)


def set_up():
    sh(f"pm clear {PACKAGE}")
    # Granted up front, so cooking mode starts its timer without Android's prompt.
    sh(f"pm grant {PACKAGE} android.permission.POST_NOTIFICATIONS")
    sh("input keyevent KEYCODE_WAKEUP")
    launch()
    tap("I am 18 or older")
    tap("I have read and agree to the Terms of Use and Disclaimer")
    tap("I agree")
    tap("Get started")
    tap("Continue")
    tap("Continue")
    if find(desc="Add", timeout=10) is None:
        sys.exit("The Library didn't open after first run")
    tap(desc="Settings")
    swipe_up(2)
    tap("Advanced")
    swipe_up(1)
    tap("Load demo data")
    if find("Demo data added", timeout=20) is None:
        sys.exit("The demo data didn't load")
    sh("input keyevent BACK")
    time.sleep(1.5)


def capture(raw, theme):
    shots = {}

    def shot(name):
        path = os.path.join(raw, f"{name}-{theme}.png")
        screenshot(path)
        shots[name] = path

    sh(f"cmd uimode night {'yes' if theme == 'dark' else 'no'}")
    time.sleep(2.5)
    # From the Library, whatever page the last pass left open.
    sh(f"am force-stop {PACKAGE}")
    launch()
    if find(desc="Add", timeout=15) is None:
        sys.exit("The Library didn't open")
    time.sleep(1)
    shot("library")
    tap(desc="Add")
    time.sleep(1)
    shot("add")
    sh("input keyevent BACK")
    time.sleep(1)
    tap("Lentil soup")
    time.sleep(1)
    shot("recipe")
    # The nutrition panel near the top of the screen.
    for _ in range(6):
        heading = find("Nutrition", timeout=1)
        if heading is not None and int(re.findall(r"\d+", heading.get("bounds"))[1]) < 1400:
            y = int(re.findall(r"\d+", heading.get("bounds"))[1])
            sh(f"input swipe 540 {y + 200} 540 400 600")
            time.sleep(1)
            break
        swipe_up(1)
    tap("All nutrients")
    shot("nutrition")
    sh("input keyevent BACK")
    time.sleep(1)
    tap("Lentil soup")
    tap("Start cooking")
    sh("input swipe 900 1200 100 1200 200")
    time.sleep(1.5)
    n = find(text="Carrots · 8 minutes")
    if n is not None:
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
        time.sleep(2)
    shot("cooking")
    # Leave no timer running for the next theme.
    if find(desc="Cancel Carrots", timeout=2) is not None:
        tap(desc="Cancel Carrots")
    return shots


def crop(path, top, bottom):
    im = Image.open(path).convert("RGB")
    return im.crop((0, top, im.width, im.height - bottom))


def rounded(im, radius, outline):
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, im.width - 1, im.height - 1), radius, fill=255)
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    ImageDraw.Draw(out).rounded_rectangle((0, 0, im.width - 1, im.height - 1), radius, outline=outline, width=2)
    return out


def write(shots, out, theme, top, bottom):
    screens = os.path.join(out, "screens")
    os.makedirs(screens, exist_ok=True)
    tiles = []
    for name, path in shots.items():
        im = crop(path, top, bottom)
        small = im.resize((480, round(im.height * 480 / im.width)), Image.LANCZOS)
        small.save(os.path.join(screens, f"{name}-{theme}.webp"), quality=86)
        if name in ("library", "recipe", "cooking"):
            tiles.append(im)
    # The banner: three screens side by side, the same height, on a transparent background.
    w, h, gap = 540, 1060, 40
    banner = Image.new("RGBA", (3 * w + 2 * gap, h), (0, 0, 0, 0))
    outline = (205, 214, 210) if theme == "light" else (52, 63, 58)
    for i, im in enumerate(tiles):
        tile = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS).crop((0, 0, w, h))
        banner.alpha_composite(rounded(tile, 28, outline), (i * (w + gap), 0))
    banner.save(os.path.join(out, f"banner-{theme}.webp"), quality=86)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", default=os.path.join(ROOT, "assets", "readme"))
    a = p.parse_args()
    raw = os.path.join(ROOT, "build", "readme-raw")
    os.makedirs(raw, exist_ok=True)
    set_up()
    top, bottom = system_bars()
    for theme in ("light", "dark"):
        write(capture(raw, theme), a.out, theme, top, bottom)
    sh("cmd uimode night no")
    print(f"Wrote {a.out}")


if __name__ == "__main__":
    main()
