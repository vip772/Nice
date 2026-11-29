"""Read-only 3180 notification signature/fingerprint check. No Gradle/APK build/device use."""
from pathlib import Path
import argparse
import hashlib
import json
import struct
import subprocess
import zipfile

CONTRACTS = {
    'processor': ('classes11.dex', 'Lcom/tencent/mm/booter/notification/m0;->a(Lcom/tencent/mm/storage/e9;JZZLjava/lang/String;ILjava/lang/String;Ljava/lang/String;Landroid/content/Intent;Z)V', 1,
                  'in sample Notify: needSound: %B, needShake: %B, msgContent: ==, msgType: %d, talker: %s, customNotify: %s, isRevokeMessage:%b'),
    'cleanup': ('classes11.dex', 'Lcom/tencent/mm/booter/notification/i0;->b()V', 1, 'needRemoveNotificationId:%s'),
    'foreground': ('classes11.dex', 'Lcom/tencent/mm/booter/notification/x;->d(Lcom/tencent/mm/booter/notification/x;Ljava/lang/String;Ljava/lang/String;IIZ)V', 9,
                   'notification.playSound: is mainUItalker: %s'),
    'sound': ('classes15.dex', 'Lvm/o;->a(Ljava/lang/String;ZZ)V', 131073, 'playSound playHandler == null'),
    'sound_alternate': ('classes15.dex', 'Lvm/x;->a(Ljava/lang/String;ZZ)V', 131073, 'playSound playHandler == null'),
    'builder': ('classes11.dex', 'Lcom/tencent/mm/booter/notification/e0;->b(Ltm/a;)Landroid/app/Notification;', 1, None),
    'item': ('classes11.dex', 'Lcom/tencent/mm/booter/notification/NotificationItem;->a(Landroid/content/Context;)V', 17, None),
    'private_dnd': ('classes8.dex', 'Lb41/d2;->S(Lcom/tencent/mm/storage/y3;)Z', 9, None),
}
EXPECTED_DEX = {
    'classes11.dex': '25e427d13ba8917bf1a523f1289fbc9f6f0ecf77b470306eace2c36926ebd7e8',
    'classes15.dex': 'bee141e07b9cc3ddd77c081d9ca7425156f7b5d66aa085d0d7f6eddde1ca5bd5',
    'classes8.dex': '3cac020aa6023c113acc6c0b8d6b916e1b2773534696228d7b9a9a9a657d74f4',
}

def digest(data):
    return hashlib.sha256(data).hexdigest()


def manifest_attributes(data):
    """Decode only AXML string pool and the root manifest's typed scalar attributes."""
    assert struct.unpack_from('<H', data)[0] == 3, 'Not Android binary XML'
    strings = []
    offset = struct.unpack_from('<H', data, 2)[0]
    while offset < len(data):
        kind, header, size = struct.unpack_from('<HHI', data, offset)
        assert size >= header >= 8 and offset + size <= len(data), 'Invalid AXML chunk'
        if kind == 1:
            count, styles, flags, start, style_start = struct.unpack_from('<IIIII', data, offset + 8)
            def length(at, utf8):
                if utf8:
                    n = data[at]
                    return (((n & 127) << 8) | data[at + 1], at + 2) if n & 128 else (n, at + 1)
                n = struct.unpack_from('<H', data, at)[0]
                return (((n & 32767) << 16) | struct.unpack_from('<H', data, at + 2)[0], at + 4) if n & 32768 else (n, at + 2)
            for index in range(count):
                at = offset + start + struct.unpack_from('<I', data, offset + header + index * 4)[0]
                if flags & 256:
                    _, at = length(at, True)
                    n, at = length(at, True)
                    strings.append(data[at:at+n].decode('utf-8'))
                else:
                    n, at = length(at, False)
                    strings.append(data[at:at+n*2].decode('utf-16-le'))
        elif kind == 0x102:
            name = struct.unpack_from('<I', data, offset + 20)[0]
            if strings[name] == 'manifest':
                start, stride, count = struct.unpack_from('<HHH', data, offset + 24)
                result = {}
                for index in range(count):
                    at = offset + 16 + start + stride * index
                    namespace, key, raw = struct.unpack_from('<III', data, at)
                    value_type = data[at + 15]
                    value = struct.unpack_from('<I', data, at + 16)[0]
                    result[strings[key]] = strings[raw] if raw != 0xffffffff else strings[value] if value_type == 3 else value
                return result
        offset += size
    raise AssertionError('Missing manifest root')


def inspect(output, dex_dir, apk, dexsql='dexsql'):
    output.mkdir(parents=True, exist_ok=True)
    records = []
    commands = []
    fingerprints = {}
    for name, expected in EXPECTED_DEX.items():
        data = (dex_dir / name).read_bytes()
        assert digest(data) == expected, 'Retained DEX fingerprint drift: ' + name
        fingerprints[name] = {'sha256': expected, 'bytes': len(data)}
    with zipfile.ZipFile(apk) as archive:
        version = manifest_attributes(archive.read('AndroidManifest.xml'))
        assert version['package'] == 'com.tencent.mm'
        assert int(version['versionCode']) == 3180 and version['versionName'] == '8.0.78', version
        for name, expected in EXPECTED_DEX.items():
            assert digest(archive.read(name)) == expected, 'APK/retained DEX mismatch: ' + name
    def run(arguments, name):
        result = subprocess.run([dexsql, '-t', '2', *arguments], capture_output=True, text=True)
        commands.append({'command': [dexsql, '-t', '2', *arguments], 'exitCode': result.returncode, 'log': name})
        (output / name).write_text(result.stdout + result.stderr)
        assert result.returncode == 0, 'DexSQL failed, evidence retained at ' + str(output / name)
        return result.stdout
    for role, (name, descriptor, flags, anchor) in CONTRACTS.items():
        dex = str(dex_dir / name)
        sql = "SELECT descriptor,access_flags FROM methods WHERE descriptor='" + descriptor + "' AND method_kind IS NOT NULL"
        meta = run(['query', '-i', dex, '-s', sql], role + '-signature.txt')
        rows = [line.split('|')[1:-1] for line in meta.splitlines() if line.startswith('|')]
        rows = [[value.strip() for value in row] for row in rows if row and row[0].strip().startswith('L')]
        assert rows == [[descriptor, str(flags)]], (role, rows)
        code = run(['decode', '-i', dex, '--method', descriptor], role + '.smali.txt')
        if anchor is not None:
            assert anchor in code, 'Missing source anchor: ' + role
        records.append({'role': role, 'descriptor': descriptor, 'accessFlags': flags, 'dex': name, 'anchor': anchor})
    d11 = str(dex_dir / 'classes11.dex')
    calls = run(['query', '-i', d11, '-s', "SELECT method,callee FROM method_calls WHERE method_class='Lcom/tencent/mm/booter/notification/x;' AND method_name='d' AND callee_class='Lvm/o;' AND callee_name='a'"], 'foreground-sound-callers.txt')
    assert 'Lvm/o;->a(Ljava/lang/String;ZZ)V' in calls
    fields = run(['query', '-i', d11, '-s', "SELECT field_descriptor,access_flags FROM class_fields WHERE (class_descriptor='Lim/c8;' AND field_name='G') OR (class_descriptor='Lcom/tencent/mm/modelbase/q0;' AND field_name='a')"], 'message-scalars.txt')
    assert 'Lim/c8;->G:Ljava/lang/String;' in fields and 'Lcom/tencent/mm/modelbase/q0;->a:Lcom/tencent/mm/storage/e9;' in fields
    source = run(['query', '-i', d11, '-s', "SELECT method,field FROM method_field_accesses WHERE field='Lim/c8;->G:Ljava/lang/String;' AND method_class IN ('Lcom/tencent/mm/booter/notification/m0;','Lcom/tencent/mm/booter/notification/x;','Lcom/tencent/mm/plugin/messenger/foundation/a2;')"], 'message-source-callers.txt')
    assert 'Lcom/tencent/mm/booter/notification/m0;->a(' in source and 'foundation/a2;->b(' in source
    result = {'status': 'PASS', 'version': {'package': version['package'], 'name': version['versionName'], 'code': int(version['versionCode'])},
              'apk': str(apk), 'binaryManifestVerified': True, 'dex': fingerprints, 'contracts': records, 'commands': commands,
              'scope': 'Read-only supplied 3180 APK/DEX metadata and bytecode. No mapping or acceptance for versionCode 3200; no Gradle/APK build, ART, OS notification, pixels or performance.'}
    (output / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
    print('PASS current APK binary manifest 8.0.78/3180, three exact DEX fingerprints, seven native notification contracts plus private DND, sound caller and real msgSource scalar; 3200 unverified', flush=True)
    return result

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--dex-dir', type=Path, default=Path('/tmp/wechat8078_dex'))
    parser.add_argument('--apk', type=Path, default=Path('/sdcard/Download/微信8078.apk'))
    parser.add_argument('--dexsql', default='dexsql')
    args = parser.parse_args()
    inspect(args.output, args.dex_dir, args.apk, args.dexsql)
