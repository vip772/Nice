from pathlib import Path
import subprocess, os, signal, time, json, hashlib, sys
r=Path('/root/Nice');os.chdir(r)
import fcntl
lock=open('/tmp/nice-textcolor-verification.lock','w')
fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
phase=sys.argv[1] if len(sys.argv)>1 else 'pre-integration'
e=r/'docs/evidence/message-text-color'/phase;e.mkdir(parents=True,exist_ok=False)
def inputs():
    paths=subprocess.check_output(['git','ls-files','-c','-o','--exclude-standard','-z']).decode().split('\0')
    return {n:hashlib.sha256((r/n).read_bytes()).hexdigest() for n in sorted(set(paths)) if n and (r/n).is_file() and not n.startswith('docs/') and not n.endswith('.md')}
before=inputs();(e/'inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
checks=[('project',['python3','scripts/check_project.py']),
('runtime-sdk',['python3','scripts/check_payment_runtime_sdk.py']),
('page-sdk',['python3','scripts/check_payment_page_sdk.py']),
('messages',['python3','scripts/check_message_details.py']),
('textcolor',['python3','scripts/check_message_text_color.py','--reuse-message-work','/tmp/nice-textcolor-final-messages']),
('monet',['python3','scripts/check_monet.py']),
('host-status',['python3','scripts/check_host_runtime_status.py']),
('coexistence',['python3','scripts/check_balance_coexistence.py']),
('plugin-script',['python3','scripts/check_plugin_script.py']),
('plugin-services',['python3','scripts/check_plugin_services.py'])]
results=[]
for name,cmd in checks:
    start=time.monotonic()
    with (e/(name+'.log')).open('w') as f:
        f.write('COMMAND '+repr(cmd)+'\n');f.flush()
        env=dict(os.environ,NICE_MESSAGE_WORK='/tmp/nice-textcolor-final-messages',GIT_PAGER='cat',PAGER='cat')
        p=subprocess.Popen(cmd,cwd=r,env=env,stdout=f,stderr=f,stdin=subprocess.DEVNULL,start_new_session=True)
        try:code=p.wait(timeout=600)
        except subprocess.TimeoutExpired:
            os.killpg(p.pid,signal.SIGTERM)
            try:p.wait(timeout=8)
            except subprocess.TimeoutExpired:os.killpg(p.pid,signal.SIGKILL);p.wait()
            code=124
        f.write('\nEXIT='+str(code)+'\n')
    results.append({'check':name,'command':cmd,'exit':code,'seconds':round(time.monotonic()-start,1)})
    (e/'results.json').write_text(json.dumps({'phase':phase,'complete':False,'checks':results},indent=2)+'\n')
    print(name,code,flush=True)
    if code:break
    if name=='messages':
        source='''import com.nice.mm.core.feature.*;public class TextColorBudgetReport {public static void main(String[] x){var p=new FeatureResourcePlan(FeatureDefinitions.all());System.out.println("FEATURES="+p.features());System.out.println("TOTAL_CACHE_BYTES="+p.total(FeatureBudget::cacheBytes));System.out.println("MAX_CACHE_BYTES="+FeatureResourcePlan.MAX_CACHE_BYTES);for(var d:FeatureDefinitions.all())System.out.println(d.id()+" "+d.budget());}}'''
        j=Path('/tmp/TextColorBudgetReport.java');j.write_text(source)
        sdk='/tmp/nice-textcolor-final-messages/sdk'
        with (e/'budget-report.txt').open('w') as f:
            subprocess.run(['javac','-cp',sdk,'-d','/tmp',str(j)],check=True,stdout=f,stderr=f)
            subprocess.run(['java','-cp','/tmp:'+sdk,'TextColorBudgetReport'],check=True,stdout=f,stderr=f)
after=inputs();(e/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
changed=[n for n in sorted(before.keys()|after.keys()) if before.get(n)!=after.get(n)]
complete=len(results)==len(checks) and all(item['exit']==0 for item in results)
(e/'results.json').write_text(json.dumps({'phase':phase,'complete':complete,'inputs_stable':not changed,'changed_inputs':changed,'input_count':len(before),'checks':results},indent=2)+'\n')
print('DONE',complete,'STABLE',not changed,flush=True)
