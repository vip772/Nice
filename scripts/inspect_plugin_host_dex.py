import struct,json,hashlib
from pathlib import Path
result=[]
for path in Path(__import__('os').environ.get('NICE_PLUGIN_DEX_DIR','/tmp/wechat8078_dex')).glob('*.dex'):
 data=path.read_bytes()
 def u32(o):return struct.unpack_from('<I',data,o)[0]
 def uleb(o):
  n=s=0
  while True:
   b=data[o];o+=1;n|=(b&127)<<s
   if b<128:return n,o
   s+=7
 strings=[]
 for i in range(u32(56)):
  o=u32(u32(60)+4*i);_,o=uleb(o);end=data.index(0,o);strings.append(data[o:end].decode('utf-8','replace'))
 types=[strings[u32(u32(68)+4*i)] for i in range(u32(64))]
 protos=[]
 for i in range(u32(72)):
  o=u32(76)+12*i;p=u32(o+8)
  args=[] if not p else [types[struct.unpack_from('<H',data,p+4+2*j)[0]] for j in range(u32(p))]
  protos.append('('+''.join(args)+')'+types[u32(o+4)])
 methods=[]
 for i in range(u32(88)):
  c,p,n=struct.unpack_from('<HHI',data,u32(92)+8*i);methods.append((types[c],strings[n],protos[p]))
 fields=[]
 for i in range(u32(80)):
  c,t,n=struct.unpack_from('<HHI',data,u32(84)+8*i);fields.append((types[c],strings[n],types[t]))
 anchors={i:s for i,s in enumerate(strings) if s in ['MicroMsg.ChattingItem','msg is null!','context item select failed, null dataTag']}
 for i in range(u32(96)):
  o=u32(100)+32*i;cls=types[u32(o)];base=u32(o+24)
  if not base:continue
  wanted=cls in ['Lgp0/j1;','Lcom/tencent/mm/storage/e9;','Lkh5/z;','Lb83/l;','Lkh5/b0;','Lv51/r0;','Lcom/tencent/mm/modelbase/m1;','Lcom/tencent/mm/modelbase/r1;','Lrn3/a1;','Lph5/n0;','Lqs5/v5;','Lb41/k7;','Lcom/tencent/mm/pluginsdk/model/app/k0;','Lcom/tencent/mm/opensdk/modelmsg/WXMediaMessage;','Lcom/tencent/mm/opensdk/modelmsg/WXFileObject;']
  if not wanted and not cls.startswith('Lcom/tencent/mm/ui/chatting/viewitems/'):continue
  counts=[]
  for _ in range(4):n,base=uleb(base);counts.append(n)
  fs=[]
  for count in counts[:2]:
   index=0
   for _ in range(count):
    d,base=uleb(base);index+=d;flags,base=uleb(base);fs.append({'name':fields[index][1],'type':fields[index][2],'flags':flags})
  ms=[]
  for count in counts[2:]:
   index=0
   for _ in range(count):
    d,base=uleb(base);index+=d;flags,base=uleb(base);code,base=uleb(base);m=methods[index];hits=set()
    if code:
     units=u32(code+12);start=code+16
     for k in range(units):
      off=start+k*2;op=data[off]
      if op==0x1a and k+1<units:
       n=struct.unpack_from('<H',data,off+2)[0]
       if n in anchors:hits.add(anchors[n])
      if op==0x1b and k+2<units:
       n=u32(off+2)
       if n in anchors:hits.add(anchors[n])
    if wanted or hits:ms.append({'name':m[1],'signature':m[2],'flags':flags,'anchors':sorted(hits)})
  if wanted or ms:result.append({'class':cls,'dex':str(path),'sha256':hashlib.sha256(data).hexdigest(),'fields':fs if wanted else [],'methods':ms})
p=Path(__file__).resolve().parents[1]/'docs/evidence/plugin-platform/host-3180-inventory.json';p.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
for item in result:
 if item['class'].startswith('Lcom/tencent/mm/ui/chatting'):
  print(item['class'],[(m['name'],m['signature'],m['anchors']) for m in item['methods']])