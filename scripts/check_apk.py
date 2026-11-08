"""Validate final debug/release packaging, not only source declarations."""
from pathlib import Path
import zipfile
import os
import subprocess
root=Path(__file__).resolve().parents[1]
for variant in ['debug','release']:
    apks=list((root/'app/build/outputs/apk'/variant).glob('*.apk'))
    assert apks,variant
    for apk in apks:
        sdk = Path(os.environ.get('ANDROID_HOME', os.environ.get('ANDROID_SDK_ROOT', '/usr/lib/android-sdk')))
        aapt = sdk/'build-tools/36.0.0/aapt2'
        tree = subprocess.check_output([str(aapt), 'dump', 'xmltree', str(apk), '--file', 'AndroidManifest.xml'], text=True)
        assert 'android.intent.category.LAUNCHER' not in tree
        assert 'de.robv.android.xposed.category.MODULE_SETTINGS' not in tree
        with zipfile.ZipFile(apk) as archive:
            assert archive.read('META-INF/xposed/java_init.list').decode().strip()=='com.nice.mm.runtime.NiceEntry'
            assert archive.read('META-INF/xposed/scope.list').decode().strip()=='com.tencent.mm'
            properties=archive.read('META-INF/xposed/module.prop').decode()
            assert 'minApiVersion=102' in properties and 'targetApiVersion=102' in properties
            dex=b''.join(archive.read(n) for n in archive.namelist() if n.endswith('.dex'))
            assert b'Lcom/nice/mm/runtime/NiceEntry;' in dex
            assert b'Lde/robv/android/xposed/' not in dex
            assert b'Lio/github/libxposed/api/XposedModule;' in dex
        print('PASS: final API102 entry, scope and dex packaging:',apk.name)
