"""Review the 3180 queue descriptors and one-call delegation in user-provided smali."""
from pathlib import Path
import argparse,hashlib,json
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--decoded',type=Path,required=True)
a=p.parse_args()
base=a.decoded/'smali_classes11'
files={name:(base/name).read_text() for name in ('gp0/j1.smali','com/tencent/mm/modelbase/r1.smali')}
def body(text,declaration):
 start=text.index('.method '+declaration)
 return text[start:text.index('.end method',start)]
queue=body(files['gp0/j1.smali'],'public static e()Lcom/tencent/mm/modelbase/r1;')
assert 'Lgp0/j1;->q()Lgp0/y;' in queue and 'Lgp0/y;->b:Lcom/tencent/mm/modelbase/r1;' in queue
send=body(files['com/tencent/mm/modelbase/r1.smali'],'public h(Lcom/tencent/mm/modelbase/m1;I)Z')
assert 'MicroMsg.NetSceneQueue' in send and 'worker thread has not been set' in send
wrapper=body(files['com/tencent/mm/modelbase/r1.smali'],'public g(Lcom/tencent/mm/modelbase/m1;)Z')
instructions=[line.strip() for line in wrapper.splitlines()[1:] if line.strip() and not line.strip().startswith(('.', '#', ':'))]
assert instructions == [
 'const/4 v0, 0x0',
 'invoke-virtual {p0, p1, v0}, Lcom/tencent/mm/modelbase/r1;->h(Lcom/tencent/mm/modelbase/m1;I)Z',
 'move-result p1',
 'return p1',
], 'Queue default-delay wrapper changed; review control flow before accepting'
result={'version':3180,'queue':'gp0.j1.e()com.tencent.mm.modelbase.r1','send':'com.tencent.mm.modelbase.r1.h(com.tencent.mm.modelbase.m1,int)boolean','files':{name:hashlib.sha256((base/name).read_bytes()).hexdigest() for name in files},'limitations':'Descriptor/control-flow evidence only; new adapter is not wired into business and has no native/device invocation acceptance.'}
out=Path(__file__).resolve().parents[1]/'docs/evidence/auto-redpacket/network-3180-smali.json'
out.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print('PASS: queue getter, native boolean send and default-delay wrapper confirmed in 3180 smali; not host execution')