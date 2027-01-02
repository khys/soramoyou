#!/usr/bin/env python3
"""Guard: merged-manifest permissions must stay on the allowlist.

This app declares INTERNET + ACCESS_COARSE_LOCATION +
RECEIVE_BOOT_COMPLETED. Compose / AndroidX dependencies (and the
:diagnostics library manifest, which also declares INTERNET) can
add permissions through library manifests. This check reads the
merged manifest produced by assemble and fails if any permission
outside the allowlist appears, so a dependency update that adds a
permission stops CI instead of shipping silently. If it stops,
examine whether the new permission is actually needed; remove it
in the app manifest (tools:node="remove") when it is not, instead
of extending the allowlist by reflex.

Usage: python3 tests/check-merged-permissions.py [merged-manifest ...]
With no arguments, every merged manifest under app/build is checked.
"""
import glob
import sys
import xml.etree.ElementTree as ET

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ALLOWED = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    # App-signature permission AndroidX adds automatically.
    "io.github.khys.soramoyou.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
}
REQUIRED = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.RECEIVE_BOOT_COMPLETED",
}


def permissions_in(path):
    tree = ET.parse(path)
    found = set()
    for elem in tree.getroot().iter():
        if elem.tag.endswith("uses-permission") or elem.tag.endswith(
            "uses-permission-sdk-23"
        ):
            name = elem.get(ANDROID_NS + "name")
            if name:
                found.add(name)
    return found


def main():
    paths = sys.argv[1:]
    if not paths:
        paths = sorted(
            glob.glob(
                "app/build/intermediates/merged_manifest*/**/AndroidManifest.xml",
                recursive=True,
            )
        )
    if not paths:
        print(
            "MERGED MANIFEST NOT FOUND: run assemble first "
            "(expected under app/build/intermediates/merged_manifest*)",
            file=sys.stderr,
        )
        return 1
    failed = False
    for path in paths:
        perms = permissions_in(path)
        extra = perms - ALLOWED
        missing = REQUIRED - perms
        if extra:
            failed = True
            print(
                f"PERMISSION NOT ON ALLOWLIST in {path}: "
                + ", ".join(sorted(extra)),
                file=sys.stderr,
            )
        if missing:
            failed = True
            print(
                f"EXPECTED PERMISSION MISSING in {path}: "
                + ", ".join(sorted(missing)),
                file=sys.stderr,
            )
        if not extra and not missing:
            print(f"merged permissions on allowlist: {path}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
