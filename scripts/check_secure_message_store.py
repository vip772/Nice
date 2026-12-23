"""Seven new settings through previous/current real ConfigStore and backup, platform storage doubles."""
import argparse
import ast
import io
import json
from pathlib import Path
import subprocess
import tarfile
from sdk_validation import load_sdk
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes',type=Path,required=True)
p.add_argument('--work',type=Path,default=Path('/tmp/nice-secure-final/store'))
a=p.parse_args()
a.work.mkdir(parents=True,exist_ok=True)
sdk,deps=load_sdk(a.sdk_classes)
fixture_script=ROOT/'scripts/check_payment_restore_runtime.py'
nodes=[]
for node in ast.parse(fixture_script.read_text()).body:
 if isinstance(node,ast.With):break
 nodes.append(node)
ns={'__file__':str(fixture_script)}
exec(compile(ast.Module(body=nodes,type_ignores=[]),str(fixture_script),'exec'),ns)
current=a.work/'current';current.mkdir(exist_ok=True)
previous=a.work/'previous';previous.mkdir(exist_ok=True)
paths=[]
for name,text in ns['fixtures'].items():
 if name.endswith('Checks.java'):continue
 path=a.work/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
names=['ConfigStore','CustomAvatarMedia','HomeBarIconMedia','PaymentMediaStore','PaymentBackupArchive',
 'MemberTitleConfigProtocol','GroupLeaveMonitorConfig','PaymentConfigProtocol','AnalysisConfigProtocol','SnsFakeConfigProtocol']
helper=ROOT/'scripts/fixtures/securemessage/SecureMessageStoreTool.java'
cp=':'.join(map(str,[current,Path('/tmp/join-json-20240303.jar'),sdk,*deps]))
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(current),*map(str,paths),
 *[str(ROOT/f'runtime/src/main/java/com/nice/mm/runtime/config/{n}.java') for n in names],str(helper)],check=True,timeout=120)
baseline='3ba937ce31e2255ab01508abd23c4b634e87a0fa'
old=[]
archive=subprocess.check_output(['git','-C',str(ROOT),'archive',baseline,'core/src/main/java'])
with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
 for member in tar.getmembers():
  if member.isfile() and member.name.endswith('.java'):
   path=a.work/'old-source'/member.name;path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(tar.extractfile(member).read());old.append(path)
for name in names:
 path=a.work/'old-source'/f'{name}.java'
 path.write_bytes(subprocess.check_output(['git','-C',str(ROOT),'show',f'{baseline}:runtime/src/main/java/com/nice/mm/runtime/config/{name}.java']))
 old.append(path)
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(previous),*map(str,old),str(helper)],check=True,timeout=120)
def run(version,action,local,backup,bits):
 classpath=str(previous)+':'+cp if version=='previous' else cp
 subprocess.run(['java','-Xmx192m','-cp',classpath,'SecureMessageStoreTool',action,str(local),str(backup),str(bits)],check=True,timeout=30)
rows=[]
for bits in [0,127,124,126]:
 case=a.work/str(bits);case.mkdir(exist_ok=True)
 run('previous','create-previous',case/'old',case/'old.zip',0)
 run('current','upgrade-local',case/'old',case/'old.zip',0)
 run('current','upgrade',case/'old-backup',case/'old.zip',0)
 run('current','create',case/'same-install',case/'new.zip',bits)
 run('previous','edit-local',case/'same-install',case/'local.zip',bits)
 run('current','verify-local',case/'same-install',case/'local.zip',bits)
 run('previous','edit',case/'old-import',case/'new.zip',bits)
 run('current','verify',case/'new-import',case/'new.zip',bits)
 rows.append({'bits':bits,'upgrade_local':True,'upgrade_backup':True,'retained_local_roundtrip':True,'backup_roundtrip':True})
result={'previous':baseline,'current':'worktree','settings':7,'format':[3,3],'cases':rows,
 'minimum_published_compatible_baseline':None,'boundary':'Actual production ConfigStore, core codec and backup archive. Android AtomicFile/SQLite/IPC doubles; no covering install or device acceptance.'}
(a.work/'result.json').write_text(json.dumps(result,indent=2)+'\n')
print('PASS seven secure settings: 4 combinations x 4 previous/current retained-store/backup paths, default-off, children retained under off masters and old edits preserved')
