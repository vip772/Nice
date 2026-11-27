"""One-shot current full SDK/Compose check using SHA-verified existing offline dependencies; no Gradle/APK."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import re
import subprocess
import sys
ROOT=Path(__file__).resolve().parents[3]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--tag',default='')
parser.add_argument('--baseline',default='9430470')
parser.add_argument('--version-name')
parser.add_argument('--version-code',type=int)
args=parser.parse_args()
assert not args.tag or re.fullmatch(r'[a-z0-9-]+',args.tag), 'Invalid evidence tag'
suffix=('-'+args.tag) if args.tag else ''
HERE=ROOT/'docs/evidence/round-avatar'
CACHE=Path('/tmp/nice-homebar-sdk-deps')
LOCK=ROOT/'docs/evidence/floating-extension/homebar-stack-settings-20261126/compile-dependencies.json'
WORK=Path('/tmp/nice-round-ui-20261127'+suffix)
REPORT=HERE/('ui-sdk'+suffix)
META=('build.gradle.kts','settings.gradle.kts','app/build.gradle.kts','core/build.gradle.kts','runtime/build.gradle.kts','script-engine/build.gradle.kts','gradle.properties')
sys.path.insert(0,str(ROOT/'scripts'))
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def snapshot():
    paths=[p for m in ('app','core','runtime','script-engine') for p in (ROOT/m/'src').rglob('*') if p.is_file() and p.suffix in ('.kt','.java')]
    paths += [p for p in (ROOT/'scripts').rglob('*') if p.is_file() and p.suffix in ('.py','.java','.kt')]
    paths += [ROOT/m for m in META] + [Path(__file__)]
    return {str(p.relative_to(ROOT)):sha(p) for p in sorted(set(paths))}
assert not WORK.exists() and not REPORT.exists(), 'Never overwrite compile evidence'
REPORT.mkdir()
normalize=lambda b:re.sub(rb'version(Name|Code)\s*=\s*[^\r\n]+',rb'version\1=VERSION',b)
baseline=subprocess.check_output(['git','rev-parse','--verify',args.baseline+'^{commit}'],cwd=ROOT,text=True).strip()
metadata={m:normalize(subprocess.check_output(['git','show',baseline+':'+m],cwd=ROOT))==normalize((ROOT/m).read_bytes()) for m in META}
assert all(metadata.values()),metadata
if args.version_name is not None or args.version_code is not None:
    assert args.version_name is not None and args.version_code is not None, 'Supply both version fields'
    app_metadata=(ROOT/'app/build.gradle.kts').read_text()
    assert re.search(r'versionName\s*=\s*"'+re.escape(args.version_name)+r'"',app_metadata)
    assert re.search(r'versionCode\s*=\s*'+str(args.version_code)+r'\b',app_metadata)
rows=json.loads(LOCK.read_text())
for row in rows:
    assert sha(CACHE/row['path'])==row['sha256'],row['path']
files=[CACHE/row['path'] for row in rows if Path(row['path']).suffix in ('.jar','.aar')]
before=snapshot();(HERE/('ui-inputs-before'+suffix+'.json')).write_text(json.dumps(before,indent=2)+'\n')
spec=importlib.util.spec_from_file_location('round_ui_checker',ROOT/'scripts/check_home_bar_ui.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
m.resolve=lambda:(files,rows)
sys.argv=['check_home_bar_ui.py','--report-dir',str(REPORT),'--classes-dir',str(WORK/'sdk')]
try:
    m.main();code=0
except SystemExit as e:code=e.code if isinstance(e.code,int) else 1
except Exception:
    import traceback;traceback.print_exc();code=1
after=snapshot();(HERE/('ui-inputs-after'+suffix+'.json')).write_text(json.dumps(after,indent=2)+'\n')
changed=sorted(k for k in set(before)|set(after) if before.get(k)!=after.get(k))
(HERE/('ui-verification'+suffix+'.json')).write_text(json.dumps({'exitCode':code,'changedInputs':changed,'inputCount':len(before),'metadataMatch':metadata,'metadataBaseline':baseline,'expectedVersionName':args.version_name,'expectedVersionCode':args.version_code,'dependencyLock':str(LOCK),'dependenciesVerified':len(rows),'scope':'full current SDK/API102/K2/Compose/javac and original bytecode/metadata guards; no Gradle/APK/R8/ART/device'},indent=2)+'\n')
assert not changed,'Input drift'
raise SystemExit(code)