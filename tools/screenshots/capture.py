"""Captures the README's screenshots on the emulator, with the demo recipes only. Forkcast's
tools/screenshots/capture.py, adapted.

  python -X utf8 tools/screenshots/capture.py [--out assets/readme]

What it does, on emulator-5554 (or ANDROID_SERIAL=emulator-NNNN; it refuses anything else):
  1. clears Forkbook's data, accepts the terms, finishes first run with the defaults, and adds the demo recipes
     through Settings › Advanced › Load demo data, then pins two of them. That's in debug builds only, and the demo recipes need the
     app's own food matching for their nutrition, so this pictures a debug build: the screens it shows are the
     same in the release build. Then two recipes go on the shopping list and a backup password is set.
  2. for light and dark (cmd uimode night): the Library, the Add sheet, a recipe, its nutrition, cooking mode
     with a timer, the shopping list, and Backup & data; then cooking mode with the recipe's video beside a timer
     (the demo's public-domain clip, so the emulator needs the internet), paused on one frame for both themes
  3. the AI review: adds "Demo AI" (tools/screenshots/fake_ai.py, a stand-in OpenAI-compatible server on this
     computer, reached through adb reverse: fixed answers, no key), pastes a short recipe, and captures its
     review in light and dark
  4. tools/screenshots/compose.py turns the raw captures into assets/readme (resized WebP, the hero banners,
     the privacy diagram, the Download button and the social preview)

Install a debug build first (ANDROID_SERIAL=emulator-5554 tools/gw.sh :app:installGithubDebug; a release build
installed there has to be uninstalled first, since the keys differ). Never run it against a phone: it clears the
app's data, and the emulator Clock app's. The emulator should be unlocked and in English (en-US).
"""
import argparse
import io
import os
import subprocess
import sys
import time

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ui  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
PACKAGE = "app.forkbook"
FAKE_AI_PORT = 8765
PASTED = ("My grandma's carrot cake: grate 3 carrots, blend them with 3 eggs, then stir in 2 cups sugar "
          "and 2 cups flour. Bake 40 minutes.")
# A made-up password for the emulator's demo data only.
DEMO_PASSWORD = "demo-kitchen-2026"


def launch():
    ui.sh(f"monkey -p {PACKAGE} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1")
    ui.wait_idle(3)


def type_text(text):
    ui.sh('input text "' + text.replace(" ", "%s").replace('"', "") + '"')


def clear_field():
    ui.sh("input keycombination 113 29")  # select all
    ui.sh("input keyevent 67")


def back(times=1):
    for _ in range(times):
        ui.sh("input keyevent 4")
        ui.wait_idle(1.2)


def back_to_library():
    for _ in range(5):
        if ui.find(desc="Shopping list", timeout=1.0) is not None and ui.find(desc="Add", timeout=0.5) is not None:
            return
        back()
    launch()


def add_to_shopping_list(recipe, untick=()):
    ui.tap(recipe)
    ui.wait_idle(1.5)
    ui.tap(desc="Add to shopping list")  # the cart in the Ingredients heading
    ui.wait_idle(1)
    for line in untick:
        ui.tap(line)
    # "Add 5 items", not the sheet's title
    button = next(n for n in ui.nodes() if n["text"].startswith("Add ") and n["text"].split()[1].isdigit())
    ui.tap_xy(button["x"], button["y"])
    ui.wait_idle(1.5)
    back_to_library()


def pin(recipe):
    """Touch and hold [recipe] in the Library, then Pin to top in the selection bar."""
    node = ui.scroll_to(recipe)
    ui.sh(f"input swipe {node['x']} {node['y']} {node['x']} {node['y']} 900")
    ui.wait_idle(1)
    ui.tap(desc="Pin to top")
    ui.wait_idle(1.5)
    back_to_library()


def set_up():
    ui.sh(f"pm clear {PACKAGE}")
    # The emulator's own Clock app can leave a ringing timer's card over the top of every screen.
    ui.sh("pm clear com.google.android.deskclock", check=False)
    # Granted up front, so cooking mode starts its timer without Android's prompt.
    ui.sh(f"pm grant {PACKAGE} android.permission.POST_NOTIFICATIONS")
    ui.sh("input keyevent KEYCODE_WAKEUP")
    launch()
    ui.find("I am 18 or older", timeout=30)  # a debug build's first start after pm clear is slow
    ui.tap("I am 18 or older")
    ui.tap("I have read and agree to the Terms of Use and Disclaimer")
    ui.tap("I agree")
    ui.tap("Get started")
    ui.tap("Continue")
    ui.tap("Continue")
    if ui.find(desc="Add", timeout=10) is None:
        raise RuntimeError("The Library didn't open after first run")
    ui.wait_idle(1.5)

    ui.tap(desc="Settings")
    ui.wait_idle(1.5)
    ui.scroll_to("Advanced")
    ui.tap("Advanced")
    ui.scroll_to("Load demo data")
    ui.tap("Load demo data")
    if ui.find("Demo data added", timeout=20) is None:
        raise RuntimeError("The demo data didn't load")
    back_to_library()

    # Two recipes pinned to the top (8.13), so the Library shows its Pinned section.
    for recipe in ("Tomato pasta", "Lentil soup"):
        pin(recipe)

    add_to_shopping_list("Lentil soup", untick=["1 tsp salt"])
    add_to_shopping_list("Tomato pasta")

    ui.tap(desc="Settings")
    ui.scroll_to("Backup & data")
    ui.tap("Backup & data")
    ui.tap("Set a backup password")
    ui.wait_idle(1)
    ui.tap("Password")
    type_text(DEMO_PASSWORD)
    ui.tap("Type it again")
    type_text(DEMO_PASSWORD)
    back()  # the keyboard
    ui.tap("Save")
    if ui.find("Set. Every backup is encrypted with it.", timeout=10) is None:
        raise RuntimeError("The backup password wasn't set")
    back_to_library()


def capture_theme(theme, raw_dir):
    ui.sh(f"cmd uimode night {'yes' if theme == 'dark' else 'no'}")
    ui.wait_idle(2.5)
    back_to_library()
    ui.wait_idle(1.5)
    shot = lambda name: ui.screenshot(os.path.join(raw_dir, f"{name}-{theme}.png"))  # noqa: E731

    shot("library")

    ui.tap(desc="Add")
    ui.wait_idle(1.5)
    shot("add")
    back()

    ui.tap("Lentil soup")
    ui.wait_idle(1.5)
    shot("recipe")
    # The nutrition panel near the top of the screen.
    size = ui.screen_size()
    for _ in range(6):
        heading = ui.find("Nutrition", timeout=1)
        if heading is not None and heading["y"] < size[1] * 0.6:
            ui.sh(f"input swipe {size[0] // 2} {heading['y'] + 200} {size[0] // 2} 400 600")
            ui.wait_idle(1)
            break
        ui.sh(f"input swipe {size[0] // 2} {int(size[1] * 0.8)} {size[0] // 2} {int(size[1] * 0.25)} 300")
        ui.wait_idle(0.8)
    ui.tap("All nutrients")
    ui.wait_idle(1)
    shot("nutrition")
    back()

    ui.tap("Lentil soup")
    ui.tap("Start cooking")
    ui.sh(f"input swipe {int(size[0] * 0.83)} {size[1] // 2} {size[0] // 10} {size[1] // 2} 200")  # past Before you start
    ui.wait_idle(1.5)
    ui.tap("Carrots · 8 minutes", timeout=4, required=False)
    ui.wait_idle(2)
    shot("cooking")
    # Leave no timer running for the next theme.
    ui.tap(desc="Cancel Carrots", timeout=2, required=False)
    back_to_library()

    ui.tap(desc="Shopping list")
    ui.wait_idle(1.5)
    shot("shopping")
    back_to_library()

    ui.tap(desc="Settings")
    ui.wait_idle(1.5)
    if ui.scroll_to("Backup & data") is not None:
        ui.tap("Backup & data")
        ui.wait_idle(2)
        shot("backup")
    back_to_library()


# Where the README's cooking-video picture pauses the demo clip: the cook's hands coating the zucchini.
VIDEO_PAUSE_AT_S = 66


def video_started(box):
    """True once the video card shows a picture: the clip opens on a blue title card, the player is black until then."""
    png = ui.adb("exec-out", "screencap -p", binary=True)
    card = Image.open(io.BytesIO(png)).convert("L").crop(box)
    return max(card.getextrema()) > 40


def capture_video(raw_dir, themes=("light", "dark")):
    """Cooking mode with the recipe's video (8.16) beside a running timer, paused on a cook at work, in both themes."""
    size = ui.screen_size()
    for theme in themes:
        ui.sh(f"cmd uimode night {'yes' if theme == 'dark' else 'no'}")
        ui.sh(f"am force-stop {PACKAGE}")  # so the video starts from the beginning, not where the last theme left it
        launch()
        back_to_library()
        ui.scroll_to("Zucchini chips")
        ui.tap("Zucchini chips")
        ui.tap("Start cooking")
        ui.sh(f"input swipe {int(size[0] * 0.83)} {size[1] // 2} {size[0] // 10} {size[1] // 2} 200")  # past Before you start
        ui.wait_idle(1.5)
        ui.tap(desc="Show the video", timeout=3, required=False)  # already shown when the last theme left it open
        video = ui.find(desc="Recipe video", timeout=10)
        if video is None:
            raise RuntimeError("The cooking video didn't open: is the emulator online?")
        end = time.time() + 30
        while not video_started(video["box"]):
            if time.time() > end or ui.find(desc="Open in browser", timeout=0.1) is not None:
                raise RuntimeError("The demo video didn't play (Wikimedia answers 429 after many loads; wait and retry)")
            time.sleep(0.3)
        time.sleep(VIDEO_PAUSE_AT_S)
        # Tap for the controls, then the middle one, Pause. One shell call, so it lands on the same second each time.
        ui.sh(f"input tap {video['x']} {video['y']}; sleep 0.5; input tap {video['x']} {video['y']}")
        ui.wait_idle(4.5)  # the controls hide
        ui.tap("Toss · 10 minutes")
        ui.wait_idle(2)
        ui.screenshot(os.path.join(raw_dir, f"cooking-video-{theme}.png"))
        ui.tap(desc="Cancel Toss", timeout=3, required=False)
        back_to_library()
    ui.sh("cmd uimode night no")


def add_demo_ai():
    """Settings › AI services › Add AI › Advanced: OpenAI-compatible, pointed at fake_ai.py."""
    back_to_library()
    ui.tap(desc="Settings")
    ui.scroll_to("AI services")
    ui.tap("AI services")
    ui.tap("Add AI")
    ui.scroll_to("Advanced: OpenAI-compatible")
    ui.tap("Advanced: OpenAI-compatible")
    ui.scroll_to("Set up manually")
    ui.tap("Set up manually")
    ui.tap("https://api.openai.com")
    clear_field()
    ui.sh(f"input text http://127.0.0.1:{FAKE_AI_PORT}")
    back()
    # Two "Model" texts: the section label and the field; the field is the lower one.
    model = max((n for n in ui.nodes() if n["text"] == "Model"), key=lambda n: n["y"])
    ui.tap_xy(model["x"], model["y"])
    ui.sh("input text demo-text")
    back()
    # The name is prefilled from the model, below its label.
    label = ui.find("Name in the list")
    field = min((n for n in ui.nodes() if n["text"] == "demo-text" and n["y"] > label["y"]), key=lambda n: n["y"])
    ui.tap_xy(field["x"], field["y"])
    clear_field()
    ui.sh("input text Demo%sAI")
    back()
    ui.tap("Save and test")
    ui.tap("Allow", timeout=15)  # the AI permission for 127.0.0.1
    if ui.find("Working", contains=True, timeout=15) is None:
        raise RuntimeError("Demo AI didn't pass its test: is fake_ai.py running and adb reverse set?")
    back_to_library()


def capture_review(raw_dir):
    """Pastes a recipe the rules can't read, waits for Demo AI, and captures its review in both themes."""
    ui.sh("cmd uimode night no")
    ui.wait_idle(2)
    back_to_library()
    ui.tap(desc="Add")
    ui.tap("Paste text")
    ui.tap("The recipe's text")
    type_text(PASTED)
    back()  # the keyboard
    ui.tap("Import")
    if ui.find("Review", timeout=30) is None:
        raise RuntimeError("The demo import didn't get to review")
    ui.tap("Review")
    ui.wait_idle(2.5)
    ui.screenshot(os.path.join(raw_dir, "review-light.png"))
    ui.sh("cmd uimode night yes")
    ui.wait_idle(3)
    ui.screenshot(os.path.join(raw_dir, "review-dark.png"))
    ui.sh("cmd uimode night no")
    back_to_library()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=os.path.join(ROOT, "assets", "readme"))
    parser.add_argument("--raw", default=os.path.join(ROOT, "build", "readme-raw"))
    parser.add_argument("--skip-setup", action="store_true", help="reuse the demo data already on the emulator")
    parser.add_argument("--skip-ai", action="store_true", help="no AI review screen (keeps the last one)")
    args = parser.parse_args()
    os.makedirs(args.raw, exist_ok=True)

    if not args.skip_setup:
        set_up()
    fake_ai = subprocess.Popen([sys.executable, "-X", "utf8", os.path.join(os.path.dirname(__file__), "fake_ai.py"),
                                "--port", str(FAKE_AI_PORT)])
    ui.adb("reverse", f"tcp:{FAKE_AI_PORT}", f"tcp:{FAKE_AI_PORT}")
    try:
        for theme in ("light", "dark"):
            capture_theme(theme, args.raw)
        capture_video(args.raw)
        if not args.skip_ai:
            add_demo_ai()
            capture_review(args.raw)
    finally:
        ui.sh("cmd uimode night no", check=False)
        ui.adb("reverse", "--remove", f"tcp:{FAKE_AI_PORT}", check=False)
        fake_ai.terminate()

    status, nav = ui.system_bar_heights()
    subprocess.run([sys.executable, "-X", "utf8", os.path.join(os.path.dirname(__file__), "compose.py"),
                    "--raw", args.raw, "--out", args.out, "--crop-top", str(status), "--crop-bottom", str(nav)], check=True)
    print(f"Done; images in {args.out}")


if __name__ == "__main__":
    main()
