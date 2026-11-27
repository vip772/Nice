"""Current integration input/provenance audit. No Gradle, device actions, staging or remote writes."""
from pathlib import Path
import hashlib,json,re,subprocess,tarfile
ROOT=Path(__file__).resolve().parents[4]
HERE=Path(__file__).resolve().parent
BASE='7b1a9a5ccaa75b75521aa624e0f7848136e0e917'
BACKUP=Path('/storage/emulated/0/1-Nice备份/round-avatar-remote-integration-20261127-091535')
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def git(*args): return subprocess.check_output(['git',*args],cwd=ROOT)
def inputs():
    paths=[p for m in ('app','core','runtime','script-engine') for p in (ROOT/m/'src').rglob('*') if p.is_file() and p.suffix in ('.java','.kt')]
    paths += [p for p in (ROOT/'scripts').rglob('*') if p.is_file() and p.suffix in ('.py','.java','.kt')]
    paths += [ROOT/p for p in ('build.gradle.kts','settings.gradle.kts','app/build.gradle.kts','core/build.gradle.kts','runtime/build.gradle.kts','script-engine/build.gradle.kts','gradle.properties','docs/evidence/round-avatar/check_ui_sdk.py')]
    return {str(p.relative_to(ROOT)):sha(p) for p in sorted(set(paths))}
def main():
    assert git('branch','--show-current').decode().strip()=='dev'
    assert git('rev-parse','HEAD').decode().strip()==BASE
    assert git('ls-files','-u')==b''
    subprocess.run(['git','diff','HEAD','--check'],cwd=ROOT,check=True)
    e=ROOT/'docs/evidence/round-avatar'
    frozen=json.loads((e/'ui-inputs-before-integration.json').read_text())
    assert frozen==inputs(), 'Current input drift'
    assert frozen==json.loads((e/'ui-inputs-after-integration.json').read_text())
    ui=json.loads((e/'ui-verification-integration.json').read_text())
    assert ui['exitCode']==0 and ui['changedInputs']==[] and ui['inputCount']==len(frozen)
    assert ui['dependenciesVerified']==81 and all(ui['metadataMatch'].values())
    assert ui['metadataBaseline']==BASE and ui['expectedVersionName']=='1.0.130' and ui['expectedVersionCode']==139
    for row in json.loads((ROOT/'docs/evidence/floating-extension/homebar-stack-settings-20261126/compile-dependencies.json').read_text()):
        assert sha(Path('/tmp/nice-homebar-sdk-deps')/row['path'])==row['sha256'], row['path']
    runtime=json.loads((HERE/'runtime-round-result.json').read_text())
    for group in ('productionInputs','checkInputs'):
        for path,digest in runtime[group].items(): assert sha(ROOT/path)==digest,path
    assert runtime['productionInputs']==json.loads((HERE/'runtime-sdk-inputs.json').read_text())
    for path,digest in json.loads((HERE/'homebar-inputs.json').read_text()).items():
        assert sha(ROOT/path)==digest,path
    budget=json.loads((HERE/'budget-current.json').read_text())
    assert budget==json.loads((e/'budget-current.json').read_text())
    upstream_plan=git('show',BASE+':core/src/main/java/com/nice/mm/core/feature/FeatureResourcePlan.java').decode()
    formula=re.search(r'MAX_CACHE_BYTES = \(([^)]+)\) \* 1024 \* 1024',upstream_plan).group(1)
    assert re.fullmatch(r'[0-9L+\s]+',formula)
    assert sum(int(n.strip().rstrip('L')) for n in formula.split('+'))*1024*1024==budget['cacheCeilingBefore']
    assert budget['cacheCeilingAfter']==451*1024*1024
    for name in ('shared-consumers','sns-final'):
        assert (e/(name+'.rc')).read_text().strip()=='1', 'Historical failure lost: '+name
    checks={}
    for name in ('project','runtime','ui-sdk','shared-consumers','pinned','home','sns','restore','floating','homebar'):
        record=json.loads((HERE/(name+'.json')).read_text())
        assert record['returnCode']==0 and (HERE/(name+'.rc')).read_text().strip()=='0',name
        assert sha(HERE/(name+'.log'))==record['logSha256'],name
        checks[name]=record
    manifest=json.loads((BACKUP/'manifest.json').read_text())
    assert sha(BACKUP/'pre-integration-worktree.tar.gz')==manifest['archiveSha256']
    missing=[n for n in manifest['files'] if not (ROOT/n).is_file()]
    assert not missing,missing
    adaptedBackup=[n for n,h in manifest['files'].items() if sha(ROOT/n)!=h]
    allowedBackup={'AGENTS.md','README.md','app/src/main/java/com/nice/mm/ui/CustomAvatarPage.kt','scripts/check_project.py','docs/evidence/round-avatar/check_ui_sdk.py','docs/ROUND_AVATAR.md','docs/evidence/round-avatar/REVIEW.md','docs/evidence/round-avatar/DELIVERY.md','docs/HOOK_COMPATIBILITY.md'}
    allowedBackup.add('docs/evidence/round-avatar/baseline.json')
    assert set(adaptedBackup)<=allowedBackup,adaptedBackup
    with tarfile.open(BACKUP/'pre-integration-worktree.tar.gz') as archive:
        old_baseline=archive.extractfile('docs/evidence/round-avatar/baseline.json').read()
        assert (e/'baseline.json').read_bytes()==old_baseline.rstrip()+b'\n', 'Only redundant EOF whitespace may change in historical baseline'
    upstream=git('diff-tree','--no-commit-id','--name-only','-r',BASE).decode().splitlines()
    adaptedUpstream=[n for n in upstream if (ROOT/n).read_bytes()!=git('show',BASE+':'+n)]
    assert set(adaptedUpstream)=={'AGENTS.md','README.md','app/build.gradle.kts','app/src/main/java/com/nice/mm/ui/CustomAvatarPage.kt','scripts/check_project.py','scripts/check_settings_rows.py'},adaptedUpstream
    assert 'scripts/check_avatar_menu_sql.py' in (ROOT/'scripts/check_project.py').read_text()
    for name in ('AGENTS.md','README.md'):
        assert not re.search(r'^(<<<<<<<|=======|>>>>>>>)',(ROOT/name).read_text(),re.M),name
    old=json.loads((e/'baseline.json').read_text())
    source=Path('/root/pl/app/src/main/java/t/mma/hooks/items/roundavatar')
    assert {p.name:sha(p) for p in source.glob('*.kt')}==old['source_hashes']
    assert git('diff',BASE,'--','runtime/src/main/java/com/nice/mm/runtime/host/avatar/AvatarMenu.kt')==b''
    assert not subprocess.check_output(['git','status','--porcelain'],cwd='/root/pl')
    for name in ('docs/ROUND_AVATAR.md','docs/evidence/round-avatar/REVIEW.md','docs/evidence/round-avatar/DELIVERY.md','docs/evidence/round-avatar/remote-integration-20261127/REVIEW.md','docs/evidence/round-avatar/remote-integration-20261127/DELIVERY.md'):
        p=ROOT/name
        for link in re.findall(r'\]\(([^)]+)\)',p.read_text()):
            if not link.startswith(('https:','http:','#')):
                resolved=(p.parent/link.split('#')[0]).resolve()
                assert resolved.is_file() or resolved==(HERE/'verification.json').resolve(),(name,link)
    changed=git('diff','HEAD','--name-only','-z').decode().split('\0')+git('ls-files','--others','--exclude-standard','-z').decode().split('\0')
    excluded={str((HERE/n).relative_to(ROOT)) for n in ('verification.json','delivery-files.json')}
    delivered={n:sha(ROOT/n) for n in sorted(set(filter(None,changed))) if n not in excluded}
    (HERE/'delivery-files.json').write_text(json.dumps(delivered,indent=2,ensure_ascii=False)+'\n')
    result={'baseHead':BASE,'branch':'dev','version':'1.0.130 (139)','frozenInputCount':len(frozen),'inputDrift':[],'successfulChecks':checks,'backupFiles':len(manifest['files']),'backupMissing':missing,'backupAdapted':adaptedBackup,'upstreamFiles':len(upstream),'upstreamByteIdentical':len(upstream)-len(adaptedUpstream),'upstreamAdapted':adaptedUpstream,'sourceHashMatch':True,'deliveryFileCount':len(delivered),'gitStatusAtAudit':git('status','--short').decode(),'scope':'source/local integration audited; staging/commit/push checked separately; Android/R8, ART, real pixels/notifications and long-term performance pending'}
    (HERE/'verification.json').write_text(json.dumps(result,indent=2,ensure_ascii=False)+'\n')
    print('PASS integration:',len(frozen),'unchanged inputs;',len(checks),'successful checks;',len(manifest['files']),'backup files restored;',len(upstream)-len(adaptedUpstream),'unchanged upstream files;',len(delivered),'delivery files inventoried')
if __name__=='__main__': main()
