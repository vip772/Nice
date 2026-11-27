"""Integrated project/restore checks, no Gradle/APK/device operations."""
from pathlib import Path
import hashlib, json, subprocess, time
ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent

def inputs():
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
            for top in ('core','runtime','app','script-engine','scripts')
            for p in (ROOT/top).rglob('*') if p.is_file()
            and p.suffix in {'.java','.kt','.py','.kts','.xml'}
            and not {'build','__pycache__'}.intersection(p.parts)}

if __name__ == '__main__':
    before=inputs();(HERE/'local-inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
    rows=[]
    for name,cmd in [('project',['python3','scripts/check_project.py']),
                     ('restore',['python3','scripts/check_payment_restore_runtime.py'])]:
        start=time.time()
        with (HERE/(name+'.log')).open('x') as log:
            result=subprocess.run(cmd,cwd=ROOT,stdout=log,stderr=subprocess.STDOUT)
        (HERE/(name+'.rc')).write_text(str(result.returncode)+'\n')
        rows.append({'name':name,'command':cmd,'rc':result.returncode,'seconds':round(time.time()-start,2)})
        print(name,result.returncode,flush=True)
    after=inputs();(HERE/'local-inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
    drift=[n for n in set(before)|set(after) if before.get(n)!=after.get(n)]
    (HERE/'local-result.json').write_text(json.dumps({'checks':rows,'inputCount':len(before),'drift':drift},indent=2)+'\n')
    raise SystemExit(int(bool(drift) or any(r['rc'] for r in rows)))
