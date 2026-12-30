"""Run guard.sh on a booted emulator and check that it stops and restores."""
import subprocess
import sys
import time

GUARD = "/data/local/tmp/guard.sh"


def sh(command):
    return subprocess.run(["adb", "shell", command], capture_output=True, text=True).stdout.strip()


def fail(why):
    print(why)
    print(sh(f"sh {GUARD} status"))
    sys.exit(1)


subprocess.run(["adb", "push", "scripts/guard.sh", GUARD], check=True, capture_output=True)
sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; svc power stayon true")
installed = sh("pm list packages").split()
# pick an app that really stays running on this image
for app in ("com.android.documentsui", "com.google.android.youtube", "com.google.android.apps.maps",
            "com.google.android.apps.docs", "com.android.camera2"):
    if "package:" + app not in installed:
        continue
    sh(f"monkey -p {app} -c android.intent.category.LAUNCHER 1")
    time.sleep(30)
    alive = sh(f"pidof {app}") and app in sh("dumpsys activity activities | grep ResumedActivity")
    sh(f"input keyevent HOME; am force-stop {app}")
    if alive:
        break
else:
    fail("no test app stays running on this image")
print("test app:", app)

report = sh(f"sh {GUARD} audit")
print(report)
if "USB debugging: 1" not in report:
    fail("audit did not report debugging state")
before = sh(f"cmd appops get {app} RUN_ANY_IN_BACKGROUND")
saver = sh("cmd netpolicy get restrict-background")
preview = sh(f"sh {GUARD} preview")
print(preview)
stopped, kept = preview.split("Left alone:")
if set(stopped.split()) & set(kept.split()):
    fail("an app is both left alone and stopped")
print(sh(f"IDLE=15 TICK=3 sh {GUARD} start"))
time.sleep(5)
if "ignore" not in sh(f"cmd appops get {app} RUN_ANY_IN_BACKGROUND"):
    fail("battery restriction not applied")
if "enabled" not in sh("cmd netpolicy get restrict-background"):
    fail("Data Saver not on")

sh(f"monkey -p {app} -c android.intent.category.LAUNCHER 1")
time.sleep(30)
if f"stopped {app}" in sh(f"cat /data/local/tmp/spinup-guard/guard.log"):
    fail(f"{app} was stopped while on screen")
if not sh(f"pidof {app}"):
    fail(f"{app} exited by itself while on screen")
print("app on screen is left running")

sh("input keyevent HOME")
time.sleep(35)
if sh(f"pidof {app}"):
    fail(f"{app} still running after it left the screen")
print("unused app was stopped")
if f"stopped {app}" not in sh(f"sh {GUARD} status"):
    fail("stop was not logged")

print(sh(f"sh {GUARD} stop"))
after = sh(f"cmd appops get {app} RUN_ANY_IN_BACKGROUND")
if "ignore" in after and "ignore" not in before:
    fail("battery setting not restored")
if sh("cmd netpolicy get restrict-background") != saver:
    fail("Data Saver not restored")
print("guard test passed")
