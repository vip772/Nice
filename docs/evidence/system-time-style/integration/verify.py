"""Verify the integrated working tree, without Gradle/APK/device interaction."""
from pathlib import Path
import hashlib, json, os, subprocess, time
ROOT = Path(__file__).resolve().parents[4]
OUT = Path(__file__).resolve().parent
WORK = Path('/tmp/nice-time-integration-118')
WORK.mkdir(exist_ok=True)
def snapshot():
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
            for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
            for p in sorted((ROOT/folder).rglob('*'))
            if p.is_file() and p.suffix in ('.java','.kt','.py','.kts','.xml','.pro')
            and 'build' not in p.parts and '__pycache__' not in p.parts}
before=json.loads((OUT/'inputs-before.json').read_text()) if (OUT/'inputs-before.json').exists() else snapshot()
(OUT/'inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
env=dict(os.environ,NICE_MESSAGE_WORK=str(WORK))
commands=[
 ('message-sdk',['python3','-u','scripts/check_message_details.py']),
 ('floating-header',['python3','-u','scripts/check_floating_header.py','--sdk',str(WORK/'sdk'),'--work',str(WORK/'header')]),
 ('floating-runtime',['python3','-u','scripts/check_floating_runtime.py','--sdk',str(WORK/'sdk')]),
 ('floating-install',['python3','-u','scripts/check_floating_install.py','--sdk',str(WORK/'sdk'),'--work',str(WORK/'install')]),
 ('compose',['python3','-u','scripts/check_payment_page_sdk.py']),
 ('native',['python3','-u','scripts/check_floating_native_contracts.py','--parser-jar',Path('/tmp/nice-native-parser-classpath.txt').read_text().strip(),'--output',str(OUT/'native-contracts.json')]),
 ('project',['python3','-u','scripts/check_project.py'])]
results=json.loads((OUT/'results.json').read_text()) if (OUT/'results.json').exists() else []
for name,cmd in commands:
    if any(row['name']==name and row['exit_code']==0 for row in results):
        continue
    start=time.monotonic()
    with (OUT/(name+'.log')).open('w') as f:
        code=subprocess.run(cmd,cwd=ROOT,env=env,stdout=f,stderr=subprocess.STDOUT).returncode
    row=dict(name=name,command=cmd,exit_code=code,seconds=round(time.monotonic()-start,2))
    results.append(row)
    (OUT/'results.json').write_text(json.dumps(results,indent=2)+'\n')
    print(name,code,flush=True)
    if code: break
after=snapshot()
(OUT/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
summary=dict(results=results,input_count=len(before),inputs_unchanged=before==after,all_passed=len(results)==len(commands) and all(x['exit_code']==0 for x in results),base=subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True).strip())
(OUT/'summary.json').write_text(json.dumps(summary,indent=2)+'\n')
raise SystemExit(0 if summary['all_passed'] and summary['inputs_unchanged'] else 1)
