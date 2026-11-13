from pathlib import Path
import subprocess, hashlib, json, os, time, sys
root=Path('/root/Nice')
evidence=root/'docs/evidence/message-details/final'
evidence.mkdir(parents=True,exist_ok=True)
def snapshot():
    listed=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=root)
    result={}
    for raw in sorted(set(listed.split(b'\0'))):
        if not raw: continue
        name=raw.decode()
        if name.startswith('docs/') or name.endswith('.md') or '/build/' in '/'+name: continue
        p=root/name
        if p.is_file(): result[name]=hashlib.sha256(p.read_bytes()).hexdigest()
    return result
suites=[('coexistence','check_balance_coexistence.py'),('profile','check_profile_extension.py'),('message','check_message_details.py'),('project','check_project.py'),('compose','check_payment_page_sdk.py')]
before=snapshot();(evidence/'inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
results=[]
for name,script in suites:
    started=time.time()
    with (evidence/(name+'.log')).open('w') as log:
        try:
            p=subprocess.run([sys.executable,'scripts/'+script],cwd=root,stdout=log,stderr=subprocess.STDOUT,timeout=480)
            code=p.returncode
        except subprocess.TimeoutExpired:
            code=124;log.write('\nTimeout; not a pass.\n')
    result={'name':name,'command':'python3 scripts/'+script,'return_code':code,'seconds':round(time.time()-started,2),'log':name+'.log','log_sha256':hashlib.sha256((evidence/(name+'.log')).read_bytes()).hexdigest()}
    results.append(result)
    (evidence/(name+'.rc')).write_text(str(code)+'\n')
    (evidence/'running.json').write_text(json.dumps(results,indent=2)+'\n')
    print(name,code,flush=True)
    if code: break

after=snapshot();(evidence/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
changed=sorted(k for k in before.keys()|after.keys() if before.get(k)!=after.get(k))
check=subprocess.run(['git','diff','--check'],cwd=root,text=True,capture_output=True)
(evidence/'diff-check.log').write_text(check.stdout+check.stderr)
record={'base_head':subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip(),'version':'1.0.43','version_code':52,'results':results,'input_count':len(before),'input_hashes_unchanged':not changed,'changed_inputs':changed,'diff_check':check.returncode,'complete':len(results)==len(suites) and not any(v['return_code'] for v in results) and not changed and check.returncode==0,'scope':'Static, SDK/API102 and Compose compilation, explicit Android/WeChat/Binder JVM boundaries. No Gradle/APK/R8, CI, ART, device or performance acceptance.'}
(evidence/'checks.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
print('complete',record['complete'],flush=True)
sys.exit(0 if record['complete'] else 1)