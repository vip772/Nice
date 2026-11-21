#!/usr/bin/env python3
"""Verify the pinned SVG contract from local files and optionally check AOSP sources."""

import argparse
import json
from pathlib import Path
import re
from urllib.request import urlopen
from zipfile import BadZipFile

from verify_chat_entry_3180 import verify


EVIDENCE_PATH = Path(__file__).resolve().with_name("svg-3180.json")


def verify_inherited_methods(evidence, decoded):
    count = 0
    for relative_path, contract in evidence["files"].items():
        absent = contract.get("absent_methods", ())
        if not absent:
            continue
        source = (decoded / relative_path).read_text(encoding="utf-8")
        methods = {line.split()[-1] for line in source.splitlines() if line.startswith(".method ")}
        for descriptor in absent:
            if descriptor in methods:
                raise ValueError(f"{relative_path}: unexpectedly declares {descriptor}")
            count += 1
    print(f"PASS {count} inherited getter checks")


def verify_aosp(sources):
    checks = {
        "porter_duff": (
            r"public boolean equals\(Object object\)",
            r"getClass\(\) != object\.getClass\(\)",
            r"mColor == other\.mColor && mMode\.nativeInt == other\.mMode\.nativeInt",
        ),
        "drawable": (
            r"int getAlpha\(\)\s*\{\s*return 0xFF;",
            r"ColorFilter getColorFilter\(\)\s*\{\s*return null;",
        ),
    }
    for name, patterns in checks.items():
        with urlopen(sources[name], timeout=15) as stream:
            source = stream.read().decode("utf-8")
        for pattern in patterns:
            if re.search(pattern, source) is None:
                raise ValueError(f"{name}: AOSP source no longer matches {pattern!r}")
    print("PASS Android 16 PorterDuffColorFilter equality and Drawable getter defaults")


def main():
    evidence = json.loads(EVIDENCE_PATH.read_text(encoding="utf-8"))
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, default=Path(evidence["apk"]["device_path"]))
    parser.add_argument("--decoded", type=Path, default=Path(evidence["decoded_root"]))
    parser.add_argument("--check-aosp", action="store_true", help="fetch Android 16 tagged sources")
    options = parser.parse_args()
    try:
        verify(evidence, options.apk, options.decoded)
        verify_inherited_methods(evidence, options.decoded)
        if options.check_aosp:
            verify_aosp(evidence["aosp"])
    except (OSError, ValueError, KeyError, BadZipFile) as error:
        parser.exit(1, f"FAIL {error}\n")


if __name__ == "__main__":
    main()
