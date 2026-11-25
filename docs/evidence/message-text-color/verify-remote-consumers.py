from pathlib import Path
import subprocess,os,signal,json,time,hashlib
r=Path('/root/Nice');e=r/'docs/evidence/message-text-color/integrated-remote-consumers';e.mkdir(exist_ok=False)
base=json.loads((r/'docs/evidence/message-text-color/integrated/inputs-after.json').read_text())
def snapshot():
 names=subprocess.check_output(['git','ls-files','-c','-o','--exclude-standard','-z'],cwd=r).decode().split('\0')
 return {n:hashlib.sha256((r/n).read_bytes()).hexdigest() for n in sorted(set(names)) if n and (r/n).is_file() and not n.startswith('docs/') and not n.endswith('.md')}
assert snapshot()==base,'Inputs drifted since main final batch'
(e/'inputs-before.json').write_text(json.dumps(base,indent=2)+'\n')
checks=[('floating-runtime',['python3','scripts/check_floating_runtime.py','--sdk','/tmp/nice-textcolor-final-messages/sdk']),('floating-install',['python3','scripts/check_floating_install.py','--sdk','/tmp/nice-textcolor-final-messages/sdk','--work','/tmp/nice-textcolor-integrated-floating']),('recovery-signals',['python3','scripts/check_host_recovery_signals.py'])]
results=[]
for name,cmd in checks:
 start=time.monotonic()
 with (e/(name+'.log')).open('w') as f:
  f.write('COMMAND '+repr(cmd)+'\n');f.flush()
  p=subprocess.Popen(cmd,cwd=r,stdout=f,stderr=f,stdin=subprocess.DEVNULL,start_new_session=True)
  try:code=p.wait(timeout=360)
  except subprocess.TimeoutExpired:os.killpg(p.pid,signal.SIGTERM);p.wait();code=124
  f.write('\nEXIT='+str(code)+'\n')
 results.append({'check':name,'command':cmd,'exit':code,'seconds':round(time.monotonic()-start,1)})
 (e/'results.json').write_text(json.dumps({'complete':False,'checks':results},indent=2)+'\n')
 print(name,code,flush=True)
 if code:break
after=snapshot();(e/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
(e/'results.json').write_text(json.dumps({'complete':len(results)==3 and all(x['exit']==0 for x in results),'inputs_stable':base==after,'input_count':len(base),'checks':results},indent=2)+'\n')