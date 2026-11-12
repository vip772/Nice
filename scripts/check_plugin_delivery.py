"""Locked-source local delivery checks only: no Gradle, APK, R8 or CI requests.
Run serially to bound compiler memory; every input and result is recorded for review.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import sys
import time

root=Path(__file__).resolve().parents[1]
evidence=root/'docs/evidence/plugin-platform/step5/final'
suites=[
    ('project','check_project.py'),
    ('isolated-script','check_plugin_script.py'),
    ('examples','check_plugin_examples.py'),
    ('services','check_plugin_services.py'),
    ('sdk','check_payment_joint_sdk.py'),
    ('compose','check_payment_page_sdk.py'),
    ('coexistence','check_balance_coexistence.py'),
]

def snapshot():
    # Include new tests/fixtures and sample source; exclude only docs/evidence and generated files.
    listed=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=root)
    files={}
    for item in sorted(set(listed.split(b'\0'))):
        if not item:
            continue
        name=item.decode('utf-8')
        if name.startswith('docs/') or name.endswith('.md') or '/build/' in '/'+name:
            continue
        path=root/name
        if path.is_file():
            files[name]=hashlib.sha256(path.read_bytes()).hexdigest()
    return files

if __name__=='__main__':
    evidence.mkdir(parents=True,exist_ok=True)
    if (evidence/'results.json').exists():
        raise SystemExit('Preserve existing evidence; move a failed run aside before another final run')
    started=time.time()
    before=snapshot()
    (evidence/'inputs-before.json').write_text(json.dumps(before,ensure_ascii=False,indent=2)+'\n')
    results=[]
    for name,script in suites:
        command=[sys.executable,'scripts/'+script]
        run_started=time.time()
        with (evidence/(name+'.log')).open('w') as log:
            try:
                result=subprocess.run(command,cwd=root,stdout=log,stderr=subprocess.STDOUT,timeout=900)
                code=result.returncode
            except subprocess.TimeoutExpired:
                code=124
                log.write('\nLocal suite timeout; this result is not a pass.\n')
        (evidence/(name+'.rc')).write_text(str(code)+'\n')
        results.append({'suite':name,'command':command,'returncode':code,'seconds':round(time.time()-run_started,3)})
        print(name,code,flush=True)
    after=snapshot()
    (evidence/'inputs-after.json').write_text(json.dumps(after,ensure_ascii=False,indent=2)+'\n')
    changes=sorted(key for key in before.keys()|after.keys() if before.get(key)!=after.get(key))
    diff=subprocess.run(['git','diff','HEAD','--check'],cwd=root,capture_output=True,text=True)
    (evidence/'diff-check.log').write_text(diff.stdout+diff.stderr)
    record={'baseline':subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip(),
            'version':'1.0.39','versionCode':48,'inputs':len(before),'stable':not changes,
            'changedInputs':changes,'suites':results,'diffCheck':diff.returncode,
            'seconds':round(time.time()-started,3),
            'androidR8':'not run','device':'pending','gradleApk':'not run','ci':'not requested'}
    (evidence/'results.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    if changes or diff.returncode or any(r['returncode'] for r in results):
        raise SystemExit(1)
    print('PASS locked local delivery:',len(results),'suites;',len(before),'unchanged inputs; Android/R8/device/performance pending',flush=True)
