"""Fail if the built APK gains a permission, an exposed component or a debug flag.

usage: check_manifest.py APK
"""
import re
import subprocess
import sys

PERMISSIONS = {
    "android.permission.EXPAND_STATUS_BAR",
    "com.android.alarm.permission.SET_ALARM",
    "android.permission.REQUEST_DELETE_PACKAGES",
}
# The home screen is the only thing other apps may open unguarded.
OPEN = {"io.spinup.launcher.MainActivity"}

tree = subprocess.run(["aapt", "dump", "xmltree", sys.argv[1], "AndroidManifest.xml"],
                      check=True, capture_output=True, text=True).stdout
elements = []  # (tag, {attribute: value})
for line in tree.splitlines():
    if m := re.match(r"\s*E: ([\w-]+)", line):
        elements.append((m[1], {}))
    elif (m := re.match(r'\s*A: (?:android:)?(\w+)(?:\(0x\w+\))?=(?:"([^"]*)"|(.*))', line)) and elements:
        elements[-1][1][m[1]] = m[2] if m[2] is not None else m[3]

bad = []
permissions = {a["name"] for t, a in elements if t.startswith("uses-permission")}
if permissions != PERMISSIONS:
    bad.append(f"permissions changed: {sorted(permissions)}")
for tag, attrs in elements:
    if attrs.get("debuggable", "").endswith("0xffffffff"):
        bad.append("APK is debuggable")
    if tag in ("activity", "activity-alias", "service", "receiver", "provider"):
        exported = attrs.get("exported", "").endswith("0xffffffff")
        print(f"{tag} {attrs['name']} exported={exported} guard={attrs.get('permission')}")
        if exported and not attrs.get("permission") and attrs["name"] not in OPEN:
            bad.append(f"{attrs['name']} is open to other apps")
        if "exported" not in attrs:
            bad.append(f"{attrs['name']} does not say whether it is exported")
print("permissions:", *sorted(permissions), sep="\n  ")
if bad:
    sys.exit("\n".join(bad))
print("manifest check passed")
