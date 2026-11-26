"""Local source-only delivery checks. Run from repository root; never invokes Gradle or Git writes."""
from pathlib import Path
import hashlib,json,subprocess,sys,time
ROOT=Path.cwd()
EVIDENCE=ROOT/'docs/evidence/home-text-color'
assert (ROOT/'core/src/main/java').is_dir()

def snapshot():
    paths=subprocess.check_output(['git','ls-files','-c','-o','--exclude-standard','-z'],cwd=ROOT).decode().split('\0')
    suffixes={'.java','.kt','.kts','.py','.xml','.pro','.properties','.toml'}
    return {name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in sorted(set(paths))
            if name and (ROOT/name).is_file() and Path(name).suffix in suffixes}

mode=sys.argv[1]
if mode=='freeze':
    data=snapshot();(EVIDENCE/'final-inputs.json').write_text(json.dumps(data,indent=2)+'\n')
    print('FROZEN',len(data),'production/validation/resource inputs')
elif mode=='verify':
    old=json.loads((EVIDENCE/'final-inputs.json').read_text());new=snapshot()
    changed=sorted(k for k in old.keys()|new.keys() if old.get(k)!=new.get(k))
    result={'inputCount':len(old),'changedInputs':changed}
    (EVIDENCE/'final-input-check.json').write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result));sys.exit(bool(changed))
elif mode=='run':
    name=sys.argv[2];command=sys.argv[3:]
    assert name.replace('-','').isalnum() and command
    output=EVIDENCE/'checks'/('final-'+name+'.log');output.parent.mkdir(exist_ok=True)
    started=time.monotonic()
    with output.open('w') as stream:
        stream.write('COMMAND '+json.dumps(command,ensure_ascii=False)+'\n');stream.flush()
        process=subprocess.run(command,cwd=ROOT,stdout=stream,stderr=subprocess.STDOUT)
    record={'command':command,'returnCode':process.returncode,'elapsedSeconds':round(time.monotonic()-started,3),'log':str(output.relative_to(ROOT))}
    path=EVIDENCE/'final-checks.json';records=json.loads(path.read_text()) if path.exists() else {}
    records[name]=record;path.write_text(json.dumps(records,ensure_ascii=False,indent=2)+'\n')
    print('\n'.join(output.read_text().splitlines()[-12:]));print(name,'RC='+str(process.returncode))
    sys.exit(process.returncode)
else:raise ValueError(mode)