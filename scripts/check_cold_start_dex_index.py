"""Check the cold DEX candidate fast path against a real, externally supplied WeChat 3180 APK."""
import argparse
import json
from pathlib import Path
import struct
import subprocess
import tempfile
import zipfile


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True, help='output from check_payment_page_sdk.py')
parser.add_argument('--host-apk', type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
receipt = json.loads((args.sdk / 'validation.json').read_text())
assert receipt['result'] == 'PASS' and not receipt['changed_inputs']
classpath = ':'.join((str(args.sdk / 'runtime'), *receipt['dependencies']))

# Sparse test copies keep only ZIP metadata: no host APK or DEX bytes are embedded in this suite.
# The unmodified copy must hit; the identical-size copy with one changed CRC must miss.
with zipfile.ZipFile(args.host_apk) as apk, args.host_apk.open('rb') as f:
    start = apk.start_dir
    f.seek(start)
    directory = bytearray(f.read())
header_size = 30
pos = 0
while directory[pos:pos + 4] == b'PK\x01\x02':
    lengths = struct.unpack_from('<HHH', directory, pos + 28)
    if directory[pos + 46:pos + 46 + lengths[0]] == b'classes.dex':
        break
    pos += 46 + sum(lengths)
else:
    raise AssertionError('classes.dex missing')

with tempfile.TemporaryDirectory(prefix='nice-cold-dex-index-') as temp:
    work = Path(temp)
    variants = []
    for name in ('replica.apk', 'different.apk'):
        path = work / name
        if variants:
            directory[pos + 16] ^= 1
        with path.open('wb') as f:
            f.write(b'PK\x03\x04' + bytes(header_size - 4))
            f.seek(start)
            f.write(directory)
        variants.append(path)
    host_method = work / 'yl/x0.java'
    host_method.parent.mkdir()
    host_method.write_text('package yl; public final class x0 { public boolean stop() { return true; } }\n')
    fixture = root / 'scripts/fixtures/coldstartdex/ColdStartDexIndexChecks.java'
    production = list((root / 'core/src/main/java').rglob('*.java'))
    production += [root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name for name in
                   ('ColdStartDexIndex.java', 'versions/v8078/HostBuildEvidence.java')]
    subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', work,
                    *map(str, production), fixture, host_method], check=True)
    subprocess.run(['java', '-cp', f'{work}:{classpath}', 'com.nice.mm.runtime.host.ColdStartDexIndexChecks',
                    args.host_apk.resolve(), *variants], check=True, timeout=30)
