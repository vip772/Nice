"""Check version-isolated cold DEX candidates against supplied WeChat APK inventories."""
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
parser.add_argument('--host-8080-apk', type=Path, help='Optional real WeChat 8.0.80/3220 APK')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
receipt = json.loads((args.sdk / 'validation.json').read_text())
assert receipt['result'] == 'PASS' and not receipt['changed_inputs']
classpath = ':'.join((str(args.sdk / 'runtime'), *receipt['dependencies']))

# Sparse test copies keep only ZIP metadata: no host APK or DEX bytes are embedded in this suite.
# The unmodified copy must hit; the identical-size copy with one changed CRC must miss.
def metadata_copies(apk_path: Path, work: Path, prefix: str):
    with zipfile.ZipFile(apk_path) as apk, apk_path.open('rb') as source:
        start = apk.start_dir
        source.seek(start)
        directory = bytearray(source.read())
    header_size = 30
    pos = 0
    while directory[pos:pos + 4] == b'PK\x01\x02':
        lengths = struct.unpack_from('<HHH', directory, pos + 28)
        if directory[pos + 46:pos + 46 + lengths[0]] == b'classes.dex':
            break
        pos += 46 + sum(lengths)
    else:
        raise AssertionError('classes.dex missing')
    copies = []
    for changed in (False, True):
        data = bytearray(directory)
        if changed:
            data[pos + 16] ^= 1
        path = work / f'{prefix}-{"different" if changed else "replica"}.apk'
        with path.open('wb') as output:
            output.write(b'PK\x03\x04' + bytes(header_size - 4))
            output.seek(start)
            output.write(data)
        copies.append(path)
    return copies


with tempfile.TemporaryDirectory(prefix='nice-cold-dex-index-') as temp:
    work = Path(temp)
    replicas78 = metadata_copies(args.host_apk, work, 'v8078')
    replicas80 = metadata_copies(args.host_8080_apk, work, 'v8080') if args.host_8080_apk else None
    host_method = work / 'yl/x0.java'
    host_method.parent.mkdir()
    host_method.write_text('package yl; public final class x0 { public boolean stop() { return true; } }\n')
    voice_method = work / 'bm/y0.java'
    voice_method.parent.mkdir()
    voice_method.write_text('package bm; public final class y0 { public long c() { return 1; } public boolean stop() { return true; } }\n')
    processors = []
    for package, apply in [('ge3', 'e'), ('xf3', 'f')]:
        processor = work / package / 'd0.java'
        processor.parent.mkdir()
        processor.write_text(f'package {package}; public final class d0 {{ public final void j() {{}} '
                             f'public final void {apply}(java.io.File file) {{}} }}' + chr(10))
        processors.append(processor)
    fixture = root / 'scripts/fixtures/coldstartdex/ColdStartDexIndexChecks.java'
    production = list((root / 'core/src/main/java').rglob('*.java'))
    production += [root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name for name in
                   ('ColdStartDexIndex.java', 'versions/HostBuildProfiles.java',
                    'versions/v8078/HostBuildEvidence.java', 'versions/v8080/HostBuildEvidence.java')]
    subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', work,
                    *map(str, production), fixture, host_method, voice_method, *processors], check=True)
    command = ['java', '-cp', f'{work}:{classpath}', 'com.nice.mm.runtime.host.ColdStartDexIndexChecks',
               args.host_apk.resolve(), *replicas78]
    if args.host_8080_apk:
        command += [args.host_8080_apk.resolve(), *replicas80]
    subprocess.run(command, check=True, timeout=30)
