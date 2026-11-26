"""Exercise the actual compiler receipt tail against real before/after class files."""
from pathlib import Path
import ast,json,subprocess,sys,types
root=Path('/root/Nice');work=Path('/tmp/nice-homebar-stack-20261126')
sys.path.insert(0,str(root/'scripts'))
source=root/'scripts/check_home_bar_ui.py'
main=next(n for n in ast.parse(source.read_text()).body if isinstance(n,ast.FunctionDef) and n.name=='main')
with_node=next(n for n in main.body if isinstance(n,ast.With))
start=next(i for i,n in enumerate(with_node.body) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='content_target_verified' for t in n.targets))
code=compile(ast.fix_missing_locations(ast.Module(body=with_node.body[start:],type_ignores=[])),str(source),'exec')
results=[]
for label,expected in [('before',1),('final',0)]:
    dest=work/('receipt-'+label);dest.mkdir(exist_ok=True)
    scope={'Path':Path,'json':json,'subprocess':subprocess,'options':types.SimpleNamespace(report_dir=dest),'output':work/(label+'-classes'),'snapshot':{},'files':list(range(80)),'changed':[],'result':types.SimpleNamespace(returncode=0),'java_result':types.SimpleNamespace(returncode=0),'returncode':0}
    rc=0
    try:exec(code,scope)
    except SystemExit as failure:rc=failure.code
    receipt=json.loads((dest/'result.json').read_text())
    assert rc==expected and receipt['returncode']==expected,(label,rc,receipt)
    assert receipt['content_target_verified']==(expected==0)
    results.append({'input':label,'process_returncode':rc,'receipt':receipt})
print('PASS actual SDK tool receipt tail: old compiled content rejected in receipt/process; fixed compiled content accepted')
(work/'receipt-check.json').write_text(json.dumps(results,indent=2)+'\n')