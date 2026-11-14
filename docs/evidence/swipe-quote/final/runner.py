from pathlib import Path
import subprocess,json,hashlib,concurrent.futures,time,os
root=Path('/root/Nice')
out=Path('/tmp/nice-swipe-final');out.mkdir(exist_ok=True)
def inputs():
    paths=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=root).decode().split('\0')
    return {p:hashlib.sha256((root/p).read_bytes()).hexdigest() for p in sorted(set(paths)) if p and (root/p).is_file() and not p.endswith('.md') and not p.startswith('docs/evidence/')}
checks={
 'swipe':(['python3','scripts/check_swipe_quote.py'],{'NICE_SWIPE_WORK':'/tmp/nice-swipe-check'}),
 'project':(['python3','scripts/check_project.py'],{}),
 'compose':(['python3','scripts/check_payment_page_sdk.py'],{}),
 'host-status':(['python3','scripts/check_host_runtime_status.py'],{}),
 'coexistence':(['python3','scripts/check_balance_coexistence.py'],{}),
 'media-ui':(['python3','scripts/check_media_ui.py'],{}),
}
before=inputs();(out/'inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
def run(key):
    command,extra=checks[key];started=time.time()
    with (out/(key+'.log')).open('w') as log:
        result=subprocess.run(command,cwd=root,env={**os.environ,**extra},stdout=log,stderr=subprocess.STDOUT)
    record={'command':command,'env':extra,'exit_code':result.returncode,'seconds':round(time.time()-started,2),'log':key+'.log'}
    (out/(key+'.json')).write_text(json.dumps(record,indent=2)+'\n');print(key,result.returncode,flush=True)
    return record
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    records=dict(zip(checks,pool.map(run,checks)))
after=inputs();(out/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
result={'checks':records,'non_document_input_count':len(before),'inputs_unchanged':before==after,'all_passed':all(v['exit_code']==0 for v in records.values())}
(out/'results.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2),flush=True)
raise SystemExit(0 if result['all_passed'] and result['inputs_unchanged'] else 1)