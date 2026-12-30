#!/usr/bin/env python3
"""Turn off every app that is not on the launcher's allowlist, over ADB.

A launcher can only refuse to open an app. The debug shell can disable it, so it
cannot run at all, without any device management tool. Nothing is deleted.

  python3 scripts/lockdown.py                    show what would be disabled
  python3 scripts/lockdown.py --apply            disable them, and save an undo file
  python3 scripts/lockdown.py --restore FILE     turn them back on

Needs adb with USB or wireless debugging on. Turn debugging off again afterwards.
"""
import argparse
import pathlib
import re
import subprocess
import sys
import time

ALLOWLIST = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/java/io/spinup/launcher/Allowlist.java"
# Kept on even though the launcher will not open them: disabling these can cost you
# updates, typing, emergency features or the home screen.
KEEP = {"io.spinup.launcher", "com.android.settings", "com.android.vending", "com.google.android.gms",
        "com.android.systemui", "com.android.phone"}
KEEP_WORDS = ("emergency", "safetyhub", "inputmethod", "webview")
PACKAGE = re.compile(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+")


def adb(*args):
    done = subprocess.run(["adb", "shell", *args], capture_output=True, text=True)
    if done.returncode:
        sys.exit(f"adb failed: {(done.stderr or done.stdout).strip()}")
    return done.stdout


def required():
    block = re.search(r"REQUIRED = new HashSet<>\(Arrays\.asList\((.*?)\)\);", ALLOWLIST.read_text(), re.S)
    names = set(re.findall(r'"([^"]+)"', block[1])) if block else set()
    if not names:
        sys.exit("could not read the allowlist; nothing was changed")
    return names


def listed(*flags):
    return set(re.findall(r"^package:(\S+)$", adb("pm", "list", "packages", *flags), re.M))


def launchable():
    out = adb("cmd", "package", "query-activities", "--brief", "--components",
              "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
    return {line.split("/")[0].strip() for line in out.splitlines() if "/" in line}


def signer(pkg):
    found = re.search(r"signatures=PackageSignatures\{.*?signatures:\[([0-9a-f, ]+)\]", adb("dumpsys", "package", pkg))
    return found[1] if found else None


def in_use():
    """The current keyboard and home app, whatever they are."""
    keep = {adb("settings", "get", "secure", "default_input_method").split("/")[0].strip()}
    home = adb("cmd", "package", "resolve-activity", "--brief",
               "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
    keep.update(line.split("/")[0].strip() for line in home.splitlines() if "/" in line)
    return keep


def plan():
    system, enabled, allow = listed("-s"), listed("-e"), required()
    platform = signer("android")
    if not platform:
        sys.exit("could not read the platform signature; nothing was changed")
    admins = set(re.findall(r"ComponentInfo\{([\w.]+)/", adb("dumpsys", "device_policy")))
    keep = (KEEP & system) | {"io.spinup.launcher"} | in_use()
    off = []
    for pkg in sorted(launchable() & enabled):
        # names are only trusted on preinstalled apps: a sideloaded app can call itself anything
        trusted_name = pkg in system and any(w in pkg.lower() for w in KEEP_WORDS)
        if not PACKAGE.fullmatch(pkg) or pkg in keep or trusted_name:
            continue
        if pkg in admins:
            print(f"! device admin, remove it by hand in Settings: {pkg}")
            continue
        if pkg in system and pkg in allow:
            continue
        if signer(pkg) == platform:
            continue
        off.append(pkg)
    return off


def main():
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("--apply", action="store_true")
    args.add_argument("--restore", type=pathlib.Path, metavar="FILE")
    opts = args.parse_args()

    if opts.restore:
        for pkg in opts.restore.read_text().split():
            if PACKAGE.fullmatch(pkg):
                print(adb("pm", "enable", pkg).strip())
        return
    off = plan()
    print(f"{len(off)} apps to disable:", *off, sep="\n  ")
    if not opts.apply:
        print("Nothing changed. Run again with --apply.")
        return
    undo = pathlib.Path(f"lockdown-undo-{time.strftime('%Y%m%d-%H%M%S')}.txt")
    undo.write_text("".join(p + "\n" for p in off))  # written first, so a partial run can be undone
    for pkg in off:
        print(adb("pm", "disable-user", "--user", "0", pkg).strip())
    print(f"Undo with: python3 scripts/lockdown.py --restore {undo}")


if __name__ == "__main__":
    main()
