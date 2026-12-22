"""Validate final debug/release packaging, not only source declarations."""
from pathlib import Path
import zipfile
import os
import subprocess
import re
root=Path(__file__).resolve().parents[1]
for variant in ['release']:
    apks=list((root/'app/build/outputs/apk'/variant).glob('*.apk'))
    assert apks,variant
    for apk in apks:
        sdk = Path(os.environ.get('ANDROID_HOME', os.environ.get('ANDROID_SDK_ROOT', '/usr/lib/android-sdk')))
        aapt = sdk/'build-tools/36.0.0/aapt2'
        tree = subprocess.check_output([str(aapt), 'dump', 'xmltree', str(apk), '--file', 'AndroidManifest.xml'], text=True)
        assert 'android.permission.POST_NOTIFICATIONS' in tree, 'Missing merged notification permission'
        assert 'android.intent.category.LAUNCHER' not in tree
        assert 'de.robv.android.xposed.category.MODULE_SETTINGS' not in tree
        assert not re.search(r'android:debuggable[^\n]*=\s*(?:true|0xffffffff)', tree), 'Release must not be debuggable'
        mapping = root/'app/build/outputs/mapping/release/mapping.txt'
        assert mapping.is_file() and re.search(r'^\S+ -> \S+:$', mapping.read_text(), re.M), 'Missing R8 mapping'
        expected = os.environ.get('EXPECTED_SIGNER_SHA256')
        if os.environ.get('ANDROID_KEYSTORE_PATH'):
            assert expected, 'Missing expected signing certificate'
            assert apk.name == 'app-release.apk', 'Unsigned release cannot be delivered'
            signer = subprocess.check_output([str(sdk/'build-tools/36.0.0/apksigner'),
                'verify', '--verbose', '--print-certs', str(apk)], text=True)
            fingerprints = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)', signer)
            assert len(fingerprints) == 1 and fingerprints[0].lower() == expected.lower(), 'Signing certificate mismatch'
            print('PASS: fixed Release signer SHA256:', expected)
        with zipfile.ZipFile(apk) as archive:
            assert archive.read('META-INF/xposed/java_init.list').decode().strip()=='com.nice.mm.runtime.NiceEntry'
            assert archive.read('META-INF/xposed/scope.list').decode().strip()=='com.tencent.mm'
            properties=archive.read('META-INF/xposed/module.prop').decode()
            assert 'minApiVersion=102' in properties and 'targetApiVersion=102' in properties
            for abi in ('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64'):
                assert f'lib/{abi}/libdexkit.so' in archive.namelist(), f'Missing DexKit native library: {abi}'
            dex=b''.join(archive.read(n) for n in archive.namelist() if n.endswith('.dex'))
            assert b'Lcom/nice/mm/runtime/NiceEntry;' in dex
            assert b'Lde/robv/android/xposed/' not in dex
            assert b'Lio/github/libxposed/api/XposedModule;' in dex
            diagnostic_value = os.environ.get('NICE_ENTRY_DIAGNOSTICS', 'false').lower()
            assert diagnostic_value in ('true', 'false'), 'Invalid NICE_ENTRY_DIAGNOSTICS value'
            diagnostic_enabled = diagnostic_value == 'true'
            diagnostic_marker = b'NiceEntryDiag v=1'
            if diagnostic_enabled:
                assert diagnostic_marker in dex, 'Enabled diagnostic build is missing NiceEntryDiag marker'
            print('PASS: entry diagnostics packaging:', 'enabled' if diagnostic_enabled else 'disabled',
                  '(marker present)' if diagnostic_marker in dex else '(marker absent)')
        print('PASS: final API102 entry, scope and dex packaging:',apk.name)

release_apks = list((root/'app/build/outputs/apk/release').glob('*.apk'))
assert len(release_apks) == 1, 'Unexpected multiple Release APKs'
print('Release APK bytes:', release_apks[0].stat().st_size)
