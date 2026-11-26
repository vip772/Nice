"""Fresh SDK/Compose compilation with the unchanged dependency graph's verified lock."""
from pathlib import Path
import sys, json, hashlib, importlib.util, subprocess, os
root=Path('/root/Nice')
sys.path.insert(0,str(root/'scripts'))
lock_path=root/'docs/evidence/floating-extension/home-bar-minsdk-build-20261126/compile-dependencies.json'
base='e4a3504b7043e61e09866227302656d56c9cab72'
# Dependency declarations have not changed from the lock's release family. Version bumps excluded.
for relative in ['build.gradle.kts','settings.gradle.kts','app/build.gradle.kts','core/build.gradle.kts','runtime/build.gradle.kts','script-engine/build.gradle.kts']:
    p=root/relative
    old=subprocess.check_output(['git','-C',str(root),'show',base+':'+relative])
    current=p.read_bytes()
    import re
    normalize=lambda b:re.sub(rb'version(Name|Code)\s*=\s*[^\r\n]+',b'version\\1=VERSION',b)
    assert normalize(old)==normalize(current),relative
rows=json.loads(lock_path.read_text())
cache=Path('/tmp/nice-homebar-sdk-deps')
for row in rows:
    p=cache/row['path']
    assert p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==row['sha256'],p
spec=importlib.util.spec_from_file_location('homebar_ui',root/'scripts/check_home_bar_ui.py')
module=importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
module.resolve=lambda:([cache/r['path'] for r in rows if not r['path'].endswith('.pom')],rows)
os.environ['NICE_ANDROID37_JAR']='/usr/lib/android-sdk/platforms/android-37.0/android.jar'
module.main()