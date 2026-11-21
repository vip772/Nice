#!/usr/bin/env python3
"""Verify the pinned APK, its relevant DEX entries, and decoded source markers."""

import argparse
import hashlib
import json
from pathlib import Path
import zipfile


EVIDENCE_PATH = Path(__file__).resolve().with_name("chat-entry-3180.json")


def verify_hash(stream, expected, description):
    actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if actual != expected:
        raise ValueError(f"{description}: SHA-256 {actual} != {expected}")


def verify(evidence, apk, decoded):
    apk_contract = evidence["apk"]
    actual_size = apk.stat().st_size
    if actual_size != apk_contract["size_bytes"]:
        raise ValueError(f"{apk}: size {actual_size} != {apk_contract['size_bytes']}")
    with apk.open("rb") as stream:
        verify_hash(stream, apk_contract["sha256"], str(apk))
    with zipfile.ZipFile(apk) as archive:
        for name, digest in apk_contract["dex_sha256"].items():
            with archive.open(name) as stream:
                verify_hash(stream, digest, name)

    marker_count = 0
    for relative_path, contract in evidence["files"].items():
        path = decoded / relative_path
        # Check the hash and markers against the same read of the decoded file.
        content = path.read_bytes()
        actual = hashlib.sha256(content).hexdigest()
        if actual != contract["sha256"]:
            raise ValueError(f"{relative_path}: SHA-256 {actual} != {contract['sha256']}")
        lines = content.decode("utf-8").splitlines()
        for line, marker in contract["marks"].items():
            index = int(line) - 1
            if not 0 <= index < len(lines) or marker not in lines[index]:
                raise ValueError(f"{relative_path}:{line}: missing {marker!r}")
            marker_count += 1

    print(f"PASS WeChat {evidence['versionName']} ({evidence['versionCode']}) APK, "
          f"{len(apk_contract['dex_sha256'])} DEX entries, "
          f"{len(evidence['files'])} decoded files and {marker_count} line markers")


def main():
    evidence = json.loads(EVIDENCE_PATH.read_text(encoding="utf-8"))
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, default=Path(evidence["apk"]["device_path"]))
    parser.add_argument("--decoded", type=Path, default=Path(evidence["decoded_root"]))
    options = parser.parse_args()
    try:
        verify(evidence, options.apk, options.decoded)
    except (OSError, KeyError, ValueError, zipfile.BadZipFile) as error:
        parser.exit(1, f"FAIL {error}\n")


if __name__ == "__main__":
    main()
