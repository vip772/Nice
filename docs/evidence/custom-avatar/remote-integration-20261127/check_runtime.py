"""Final integrated avatar/ordering/homebar runtime checks; explicit platform doubles."""
from pathlib import Path
import hashlib, json, subprocess, sys, time
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent
WORK=Path('/tmp/nice-avatar-integrated-20261127')
sys.path.insert(0,str(ROOT/'scripts'))
from avatar_runtime_fixtures import production_inputs

def snapshots():
    paths=[p for top in ('app','core','runtime','script-engine','scripts') for p in (ROOT/top).rglob('*')
           if p.is_file() and p.suffix in {'.java','.kt','.py','.kts','.xml'} and not {'build','__pycache__'}.intersection(p.parts)]
    paths += [Path(__file__),HERE/'IntegratedRegistrationChecks.java']
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}

if __name__=='__main__':
    before=snapshots();(HERE/'runtime-inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
    rows=[]
    def run(name,command):
        start=time.time()
        with (HERE/(name+'.log')).open('x') as log:
            p=subprocess.run(command,cwd=ROOT,stdout=log,stderr=subprocess.STDOUT)
        (HERE/(name+'.rc')).write_text(str(p.returncode)+'\n')
        rows.append({'name':name,'command':command,'rc':p.returncode,'seconds':round(time.time()-start,2)})
        print(name,p.returncode,flush=True)
        if p.returncode: raise subprocess.CalledProcessError(p.returncode,command)
    try:
        run('avatar',['python3','scripts/check_custom_avatar.py','--reuse-sdk',str(WORK)])
        avatar=json.loads((WORK/'avatar-result.json').read_text())
        (HERE/'avatar-inputs.json').write_text(json.dumps(avatar,indent=2)+'\n')
        namespace=production_inputs()
        fixtures=Path(avatar['classes']);sdk=WORK/'sdk';deps=namespace['deps']
        cp=':'.join(map(str,[fixtures,Path('/tmp/join-json-20240303.jar'),sdk,*deps]))
        tests=WORK/'registration';tests.mkdir(exist_ok=False)
        run('registration-compile',['javac','--release','17','-cp',cp,'-d',str(tests),str(HERE/'IntegratedRegistrationChecks.java')])
        run('registration',['java','-ea','-Dnice.install.files='+str(WORK/'registration-files'),'-cp',str(tests)+':'+cp,'com.nice.mm.runtime.IntegratedRegistrationChecks'])
        run('homebar-runtime',['python3','scripts/check_home_bar_runtime.py','--sdk',str(sdk),'--work','/tmp/nice-avatar-homebar-regression-20261127'])
    finally:
        after=snapshots();(HERE/'runtime-inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
        drift=[n for n in set(before)|set(after) if before.get(n)!=after.get(n)]
        (HERE/'runtime-result.json').write_text(json.dumps({'checks':rows,'inputCount':len(before),'drift':drift},indent=2)+'\n')
    assert not drift, drift
