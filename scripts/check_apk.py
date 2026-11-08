"""Validate final debug/release packaging, not only source declarations."""
from pathlib import Path
import zipfile
root=Path(__file__).resolve().parents[1]
for variant in ['debug','release']:
    apks=list((root/'app/build/outputs/apk'/variant).glob('*.apk'))
    assert apks,variant
    for apk in apks:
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
