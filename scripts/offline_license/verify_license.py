#!/usr/bin/env python3
"""Verify one Nice license against the public key, device ID and a fixed test time."""
import argparse
import base64
import pathlib
import subprocess
import tempfile

PERMANENT_EXPIRY = 253_402_300_799_999  # 9999-12-31T23:59:59.999Z
PUBLIC_KEY = """-----BEGIN PUBLIC KEY-----
MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE89oepaQqjfDjY3OKq/bIpWyLAF07U0e0H48+bPH2cQT8netgNOg9iEZyZ3iMQXv62Tg9pB/CpcKid7zm33qvRw==
-----END PUBLIC KEY-----
"""


def verify(code: str, device: str, now: int) -> bool:
    fields = code.strip().split(".")
    if len(fields) != 5 or fields[0] != "NICE1" or fields[1] != device:
        return False
    try:
        issued, expires = int(fields[2]), int(fields[3])
        signature = base64.urlsafe_b64decode(fields[4] + "=" * (-len(fields[4]) % 4))
    except (ValueError, TypeError):
        return False
    if issued < 0 or expires <= issued or (expires != PERMANENT_EXPIRY and expires <= now) or issued > now + 300_000:
        return False
    payload = f"NICE-OFFLINE-LICENSE-V1\n{device}\n{issued}\n{expires}".encode()
    with tempfile.TemporaryDirectory(prefix="nice-license-check-") as temporary:
        root = pathlib.Path(temporary)
        (root / "key.pem").write_text(PUBLIC_KEY, encoding="ascii")
        (root / "payload").write_bytes(payload)
        (root / "signature").write_bytes(signature)
        result = subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(root / "key.pem"),
                                 "-signature", str(root / "signature"), str(root / "payload")],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        return result.returncode == 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("code")
    parser.add_argument("device_id")
    parser.add_argument("--now-ms", type=int, required=True)
    args = parser.parse_args()
    print("PASS" if verify(args.code, args.device_id, args.now_ms) else "FAIL")
    return 0 if verify(args.code, args.device_id, args.now_ms) else 1


if __name__ == "__main__":
    raise SystemExit(main())