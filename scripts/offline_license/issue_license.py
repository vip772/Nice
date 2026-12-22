#!/usr/bin/env python3
"""Issue a device-bound Nice offline license using the owner-only private key."""
from __future__ import annotations
import argparse
import base64
import datetime as dt
import pathlib
import subprocess
import sys
import tempfile


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("device_id", help="64 lowercase hex characters shown by Nice")
    duration = parser.add_mutually_exclusive_group(required=True)
    duration.add_argument("--days", type=int, help="license duration, from 1 to 36500 days")
    duration.add_argument("--expires", help="UTC expiry in ISO-8601, e.g. 2027-12-31T23:59:59Z")
    parser.add_argument("--key", type=pathlib.Path, default=pathlib.Path.home() / ".nice-license/private.pem")
    parser.add_argument("--output", type=pathlib.Path, help="optional file; otherwise print the code")
    args = parser.parse_args()
    device_id = args.device_id.strip()
    if len(device_id) != 64 or any(c not in "0123456789abcdef" for c in device_id):
        parser.error("device_id must be 64 lowercase hex characters")
    if not args.key.is_file():
        parser.error(f"private key not found: {args.key}")

    issued = int(dt.datetime.now(dt.timezone.utc).timestamp() * 1000)
    if args.days is not None:
        if not 1 <= args.days <= 36500:
            parser.error("--days must be from 1 to 36500")
        expires = issued + args.days * 86_400_000
    else:
        try:
            expiry = dt.datetime.fromisoformat(args.expires.replace("Z", "+00:00"))
            if expiry.tzinfo is None:
                raise ValueError("timezone required")
            expires = int(expiry.astimezone(dt.timezone.utc).timestamp() * 1000)
        except ValueError as failure:
            parser.error(f"invalid --expires: {failure}")
        if expires <= issued:
            parser.error("expiry must be in the future")

    payload = f"NICE-OFFLINE-LICENSE-V1\n{device_id}\n{issued}\n{expires}".encode()
    with tempfile.TemporaryDirectory(prefix="nice-license-") as temporary:
        data = pathlib.Path(temporary) / "payload"
        signature = pathlib.Path(temporary) / "signature"
        data.write_bytes(payload)
        try:
            subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(args.key), "-out", str(signature), str(data)],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        except subprocess.CalledProcessError as failure:
            parser.error("signing failed: " + failure.stderr.decode(errors="replace").strip())
        sig = base64.urlsafe_b64encode(signature.read_bytes()).decode().rstrip("=")
    code = f"NICE1.{device_id}.{issued}.{expires}.{sig}"
    if args.output:
        args.output.write_text(code + "\n", encoding="ascii")
        print(f"授权码已生成：{args.output}")
        print(f"到期时间：{dt.datetime.fromtimestamp(expires / 1000, dt.timezone.utc).isoformat()}")
    else:
        print(code)
    return 0


if __name__ == "__main__":
    sys.exit(main())
