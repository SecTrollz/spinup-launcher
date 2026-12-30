"""Fail if a built app can use the network or exposes an unexpected component."""
import glob
import sys
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
# The home screen entry points are the only things other apps may open unguarded.
ALLOWED = {"io.spinup.launcher.MainActivity", "io.spinup.launcher.helper.FakeHomeActivity"}

paths = glob.glob("app/build/intermediates/merged_manifests/*/AndroidManifest.xml")
if len(paths) < 2:
    sys.exit(f"expected debug and release manifests, found {paths}")
bad = []
for path in paths:
    root = ET.parse(path).getroot()
    permissions = sorted(p.get(A + "name") for p in root.findall("uses-permission"))
    print(path, *permissions, sep="\n  ")
    if "android.permission.INTERNET" in permissions:
        bad.append(f"{path}: has internet permission")
    for c in root.find("application"):
        if c.tag not in ("activity", "activity-alias", "service", "receiver", "provider"):
            continue
        name = c.get(A + "name")
        if c.get(A + "exported") == "true":
            guard = c.get(A + "permission")
            print(f"  exported {c.tag} {name} guard={guard}")
            if not guard and name not in ALLOWED:
                bad.append(f"{path}: {name} is open to other apps")
if bad:
    sys.exit("\n".join(bad))
print("manifest check passed")
