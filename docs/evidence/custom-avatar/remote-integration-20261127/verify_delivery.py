"""Verify the exact integrated source/test inputs and prospective commit payload."""
from pathlib import Path
import hashlib,json,re,subprocess,datetime
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent

def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def command(args):return subprocess.check_output(args,cwd=ROOT,text=True).strip()
def validate(data,absolute=False):
    drift=[n for n,digest in data.items() if not (Path(n) if absolute else ROOT/n).is_file()
           or sha(Path(n) if absolute else ROOT/n)!=digest]
    assert not drift,drift
    return len(data)

if __name__=='__main__':
    local=json.loads((HERE/'local-result.json').read_text());runtime=json.loads((HERE/'runtime-result.json').read_text())
    assert not local['drift'] and not runtime['drift']
    assert all(r['rc']==0 for r in local['checks']+runtime['checks'])
    counts={'local':validate(json.loads((HERE/'local-inputs-after.json').read_text())),
            'runtime':validate(json.loads((HERE/'runtime-inputs-after.json').read_text()))}
    avatar=json.loads((HERE/'avatar-inputs.json').read_text())
    for name in ('productionInputs','checkInputs','dependencies'):
        counts['avatar '+name]=validate(avatar[name],name=='dependencies')
    sdk=HERE/'sdk'
    full=json.loads((sdk/'verification.json').read_text())
    assert full['validForCurrentWorkingTree']
    counts['SDK']=validate(json.loads((sdk/'all-inputs-after.json').read_text()),True)
    # New reports/logs are intentionally outside compiled source inputs; check their links and whitespace.
    changed=command(['git','diff','--name-only','HEAD']).splitlines()
    changed+=command(['git','ls-files','--others','--exclude-standard']).splitlines()
    files=sorted(set(n for n in changed if n and (ROOT/n).is_file()))
    broken=[];links=0;whitespace=[]
    for name in files:
        p=ROOT/name
        if p.suffix not in {'.java','.kt','.py','.md','.kts'}:continue
        text=p.read_text()
        # Old evidence is immutable; no self-referential report hashes are required.
        if p.suffix in {'.java','.kt','.py','.kts'}:
            whitespace.extend([name,i] for i,line in enumerate(text.splitlines(),1) if line.rstrip()!=line)
        if p.suffix=='.md' and ('remote-integration-20261127' in name or name in {'README.md','AGENTS.md','docs/CUSTOM_AVATAR.md','docs/evidence/custom-avatar/REVIEW.md','docs/evidence/custom-avatar/DELIVERY.md'}):
            for target in re.findall(r'\]\(([^)]+)\)',text):
                target=target.strip('<>')
                if '://' in target or target.startswith('#'):continue
                dest=(p.parent/target.split('#')[0]).resolve();links+=1
                if dest!= (HERE/'verification.json').resolve() and not dest.exists():broken.append([name,target])
    assert not broken,broken
    assert not whitespace,whitespace
    for args in (['git','diff','--check'],['git','diff','--cached','--check']):subprocess.run(args,cwd=ROOT,check=True)
    assert not command(['git','diff','--name-only','--diff-filter=U'])
    assert not command(['git','-C','/root/workspace/pl','status','--porcelain'])
    payload={n:sha(ROOT/n) for n in files if (ROOT/n).resolve()!=(HERE/'verification.json').resolve()}
    result={'time':datetime.datetime.now().astimezone().isoformat(),'branch':command(['git','branch','--show-current']),
            'base':command(['git','rev-parse','HEAD']),'originAtVerification':command(['git','rev-parse','origin/dev']),
            'checks':local['checks']+runtime['checks'],'counts':counts,'links':links,'brokenLinks':broken,
            'sourcePlClean':True,'diffCheck':0,'payloadFileCount':len(payload),'payloadSha256':payload,
            'scope':'current integrated local source/SDK/JVM only, not Android/R8/ART/pixels/delivery/performance'}
    (HERE/'verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({k:v for k,v in result.items() if k!='payloadSha256'},ensure_ascii=False,indent=2))
