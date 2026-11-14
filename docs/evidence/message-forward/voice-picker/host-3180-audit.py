from pathlib import Path
import re,struct,json,hashlib,subprocess
r=Path('/root/Nice');fw=r/'runtime/src/main/java/com/nice/mm/runtime/host/forward'
expected=set()
for p in fw.glob('*.kt'):
    for raw in re.findall(r'"(L[^"\n]+;->[^"\n]+)"',p.read_text()):
        raw=raw.replace('\\$', '$')
        if '$it' not in raw: expected.add(raw)
for typ in ('gc','ea'):expected.add('Lcom/tencent/mm/plugin/fav/ui/'+typ+';->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V')
for typ in ('v1','w4'):expected.add('Lcom/tencent/mm/plugin/fav/ui/'+typ+';->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V')
for typ in ('hc','ia','a2','a5'):expected.add('Lcom/tencent/mm/plugin/fav/ui/'+typ+';->onMMMenuItemSelected(Landroid/view/MenuItem;I)V')
s=(fw/'SnsContextMenuLocator.kt').read_text();print('SNS_LOCATOR',s)
for typ in ('com/tencent/mm/plugin/sns/ui/listener/c','gk4/c','gk4/d','gk4/n0'):expected.add('L'+typ+';->onMMMenuItemSelected(Landroid/view/MenuItem;I)V')

expected.update({
    'Lv61/o;-><init>(Ljava/lang/String;I)V',
    'Lv61/o;-><init>(Ljava/lang/String;Z)V',
    'Lcom/tencent/mm/sdk/platformtools/e4;-><init>(Lcom/tencent/mm/sdk/platformtools/d4;Z)V',
    'Lpv/p0;->ej(Lou5/x;Ljava/lang/String;Z)Ljava/lang/String;',
})
wanted={s.split('->')[0] for s in expected} | {'Lcom/tencent/mm/ui/chatting/component/n5;', 'Lcom/tencent/mm/ui/chatting/component/l5;', 'Lkj5/i4;', 'Lcom/tencent/mm/ui/MMBaseActivity;'}
found={}; inventories=[]
for path in sorted(Path('/tmp/wechat8078_dex').glob('*.dex')):
    d=path.read_bytes()
    def u32(o):return struct.unpack_from('<I',d,o)[0]
    def uleb(o):
        n=s=0
        while True:
            b=d[o];o+=1;n|=(b&127)<<s
            if b<128:return n,o
            s+=7
    strings=[]
    for i in range(u32(56)):
        o=u32(u32(60)+i*4);_,o=uleb(o);strings.append(d[o:d.index(0,o)].decode('utf-8','replace'))
    types=[strings[u32(u32(68)+4*i)] for i in range(u32(64))]
    protos=[]
    for i in range(u32(72)):
        o=u32(76)+12*i;p=u32(o+8)
        args=[] if not p else [types[struct.unpack_from('<H',d,p+4+2*j)[0]] for j in range(u32(p))]
        protos.append('('+''.join(args)+')'+types[u32(o+4)])
    methods=[]
    for i in range(u32(88)):
        c,p,n=struct.unpack_from('<HHI',d,u32(92)+8*i);methods.append((types[c],strings[n],protos[p]))
    fields=[]
    for i in range(u32(80)):
        c,t,n=struct.unpack_from('<HHI',d,u32(84)+8*i);fields.append((types[c],strings[n],types[t]))
    for i in range(u32(96)):
        o=u32(100)+32*i;cls=types[u32(o)];off=u32(o+24)
        if cls not in wanted or not off:continue
        counts=[]
        for _ in range(4):n,off=uleb(off);counts.append(n)
        fs=[];ms=[]
        for count in counts[:2]:
            idx=0
            for _ in range(count):
                delta,off=uleb(off);idx+=delta;flags,off=uleb(off);_,n,t=fields[idx];fs.append(dict(name=n,type=t,flags=flags))
        for count in counts[2:]:
            idx=0
            for _ in range(count):
                delta,off=uleb(off);idx+=delta;flags,off=uleb(off);code,off=uleb(off);_,n,sig=methods[idx]
                desc=cls+'->'+n+sig;ms.append(dict(name=n,signature=sig,flags=flags,code=code))
                if desc in expected:found[desc]=dict(descriptor=desc,dex=str(path),sha256=hashlib.sha256(d).hexdigest(),flags=flags)
        inventories.append(dict(**{'class':cls},superclass=types[u32(o+8)] if u32(o+8)!=0xffffffff else '',dex=str(path),sha256=hashlib.sha256(d).hexdigest(),fields=fs,methods=ms))
missing=sorted(expected-set(found));Path(__file__).with_name('host-3180-exact-inventory.json').write_text(json.dumps(inventories,ensure_ascii=False,indent=2)+'\n');Path(__file__).with_name('host-3180-exact-contracts.json').write_text(json.dumps(list(found.values()),ensure_ascii=False,indent=2)+'\n')
print('DECLARED',len(found),'EXPECTED',len(expected),'MISSING',missing)
for item in inventories:
    if item['class'] in {s.split('->')[0] for s in missing}:
        print('MISSING_CLASS',item['class'],'SUPER',item['superclass']);print([(m['name'],m['signature']) for m in item['methods'] if any(n in m['name'] for n in ['x3','g','E'])])
assert not missing, missing
print('PASS exact declared forward targets; inherited destruction intentionally uses owned lifecycle callback')
