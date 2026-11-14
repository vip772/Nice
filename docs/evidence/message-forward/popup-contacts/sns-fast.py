from pathlib import Path
import ast
import subprocess
import os
r = Path('/root/Nice')
p = r / 'scripts/check_custom_balance.py'
nodes=[]
for n in ast.parse(p.read_text()).body:
    if isinstance(n, ast.With): break
    nodes.append(n)
ns={'__file__':str(p)}
import sys
sys.path.insert(0,str(r/'scripts'))
exec(compile(ast.Module(body=nodes,type_ignores=[]),str(p),'exec'),ns)
w = Path('/tmp/nice-forward-popup-final-work')
cp=':'.join(map(str,[w,w/'sdk',*ns['deps']]))
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(w),str(r/'scripts/fixtures/forward/ForwardSharedChecks.java'),str(r/'scripts/fixtures/forward/ForwardSnsMenuChecks.java')],check=True)
xml=next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
cp=str(xml)+':/tmp/join-json-20240303.jar:'+cp
for suite in ('ForwardSnsMenuChecks','ForwardSharedChecks','ForwardOwnershipChecks','ForwardCombinationChecks','ForwardShareFilesChecks'):
    subprocess.run(['java','-Dnice.install.source='+str(p),'-Dnice.install.files='+str(w/'host-files'),'-Dnice.profile.files='+str(w/'profile-files'),'-cp',cp,'com.nice.mm.runtime.'+suite],check=True,timeout=120)