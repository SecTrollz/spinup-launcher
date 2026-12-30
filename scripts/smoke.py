"""Drive the installed launcher on an emulator and fail on any crash.

usage: smoke.py SIGNED_APK   (an emulator must already be booted)
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "io.spinup.launcher"


def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, capture_output=True, text=True).stdout


def nodes():
    for _ in range(10):
        adb("shell", "rm", "-f", "/sdcard/ui.xml", check=False)  # never read an old screen
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
        if xml.startswith("<?xml"):
            return list(ET.fromstring(xml.encode()).iter("node"))
        time.sleep(2)
    sys.exit("could not read the screen")


def find(text):
    for _ in range(8):
        for n in nodes():
            if n.get("text", "").lower() == text.lower() and n.get("package") == PKG:
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                return (x1 + x2) // 2, (y1 + y2) // 2
        time.sleep(1)
    print([n.get("text") for n in nodes() if n.get("text")])
    sys.exit(f"not on screen: {text}")


def tap(text):
    x, y = find(text)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)


def swipe(x1, y1, x2, y2, ms=150):
    adb("shell", "input", "swipe", *map(str, (x1, y1, x2, y2, ms)))
    time.sleep(2)


def shot(name):
    os.makedirs("screens", exist_ok=True)
    with open(f"screens/{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, stdout=f)


def home():
    adb("shell", "input", "keyevent", "HOME")
    time.sleep(2)


adb("install", "-r", sys.argv[1])
adb("shell", "cmd", "package", "set-home-activity", f"{PKG}/.MainActivity")
adb("logcat", "-c")
w, h = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
home()
find("Spinup")
print("home screen shown")
shot("home")

def open_drawer():
    for attempt in range(1, 4):  # a slow emulator can drop the first gesture
        swipe(w // 2, h * 3 // 4, w // 2, h // 4)
        if not any(n.get("text") == "Swipe up for all apps" for n in nodes()):
            return
        print(f"swipe up not registered, attempt {attempt}")


def resumed():
    out = adb("shell", "dumpsys", "activity", "activities")
    return [line.strip() for line in out.splitlines() if "ResumedActivity" in line]


open_drawer()
find("Settings")  # listed, because it is on the allowlist
shot("drawer")
adb("shell", "input", "text", "Settin")  # a single match opens by itself
time.sleep(5)
if not any("com.android.settings" in line for line in resumed()):
    print("resumed:", resumed())
    print("on screen:", [n.get("text") for n in nodes() if n.get("text")])
    print(adb("logcat", "-d", "-t", "200", "ActivityTaskManager:I", "ActivityManager:I", "AndroidRuntime:E", "*:S"))
    sys.exit("Settings did not open from the drawer")
print("app drawer and search open an allowed app")
home()

swipe(w // 2, h * 2 // 3, w // 2, h * 2 // 3, 2000)  # long press: settings
find("Appearance")
tap("Theme mode")
tap("Dark")
find("Appearance")
print("settings and theme change work")
shot("settings")
def back_to_settings():
    for _ in range(2):  # the first press may only close the keyboard
        adb("shell", "input", "keyevent", "BACK")
        time.sleep(2)
        if any(n.get("text") == "Appearance" for n in nodes()):
            return
    find("Appearance")


tap("Blocked apps")
for _ in range(15):  # wait for the list to replace the settings page
    if not any(n.get("text") == "Appearance" for n in nodes()):
        break
    time.sleep(1)
else:
    sys.exit("Blocked apps page did not open")
time.sleep(2)
back_to_settings()
print("blocked apps page works")
tap("Hidden apps")
find("No apps found")
adb("shell", "input", "keyevent", "BACK")
home()

tap("Spinup")
tap("Run")
find("Cancel")
shot("run")
print("run screen works")
home()
find("Spinup")

crashes = adb("logcat", "-d", "-b", "crash")
if PKG in crashes:
    sys.exit(crashes)
print("smoke test passed")
