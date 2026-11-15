from pathlib import Path
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
import hashlib, json, os, subprocess, time
ROOT=Path(__file__).resolve().parents[4]
OUT=ROOT/'docs/evidence/game-emoji/final'
OUT.mkdir(parents=True,exist_ok=True)
def inputs():
    names=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=ROOT).decode().split('\0')
    return {name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in sorted(set(names)) if name and not name.startswith('docs/') and name!='AGENTS.md' and (ROOT/name).is_file()}
def save(name,value):
    (OUT/name).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n')
before=inputs();save('inputs-before.json',before)
save('environment.json',{'started_at':datetime.now(timezone.utc).isoformat(),'nice_head':subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True).strip(),'pl_head':subprocess.check_output(['git','-C','/root/pl','rev-parse','HEAD'],text=True).strip(),'commands_only':'Python, javac, java, Kotlin/Compose compiler; no Gradle/APK/R8/device/CI'})
JOBS={'project':'check_project.py','compose':'check_payment_page_sdk.py','game':'check_game_emoji.py','balance':'check_balance_coexistence.py','status':'check_host_runtime_status.py'}
results={}
save('results.json',{'state':'running','results':results})
def run(item):
    name,script=item;cmd=['python3','scripts/'+script];start=time.monotonic()
    env=dict(os.environ,PYTHONUNBUFFERED='1',GIT_PAGER='cat')
    if name=='game':env['NICE_GAME_WORK']='/tmp/nice-game-checks/runtime-final'
    with (OUT/(name+'.log')).open('w') as log:
        log.write('Command: '+' '.join(cmd)+'\n');log.flush()
        try:
            child=subprocess.Popen(cmd,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            try:rc=child.wait(timeout=1000)
            except subprocess.TimeoutExpired:
                import signal
                os.killpg(child.pid,signal.SIGTERM);child.wait(timeout=20);rc=124
        except Exception as error:
            rc=-1;log.write(type(error).__name__+': '+str(error)+'\n')
    return name,{'command':cmd,'returncode':rc,'seconds':round(time.monotonic()-start,2),'log':name+'.log'}
with ThreadPoolExecutor(max_workers=2) as pool:
    for future in as_completed([pool.submit(run,item) for item in JOBS.items()]):
        name,result=future.result();results[name]=result;save('results.json',{'state':'running','results':results});print(name,result,flush=True)
after=inputs();save('inputs-after.json',after)
changed=[name for name in sorted(before.keys()|after.keys()) if before.get(name)!=after.get(name)]
save('input-stability.json',{'before_count':len(before),'after_count':len(after),'identical':not changed,'changed':changed})
passed=not changed and all(value['returncode']==0 for value in results.values()) and len(results)==len(JOBS)
save('results.json',{'state':'passed' if passed else 'failed','results':results})
print('FINAL',passed,'inputs',len(before),'changed',changed,flush=True)
raise SystemExit(0 if passed else 1)
