"""Read actual host DEX metadata and payment anchors without loading host code."""
import argparse, hashlib, json, struct, zipfile
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--apk',required=True,type=Path)
p.add_argument('--output',required=True,type=Path)
p.add_argument('--include-reply-anchors',action='store_true',help='Include source send API discovery anchors')
p.add_argument('--include-message-anchors',action='store_true',help='Include dkAddMsg/processAddMsg candidate discovery')
a=p.parse_args()
anchors=('cgi-bin/mmpay-bin/receivewxhb','receivehongbao','receiveunion','cgi-bin/mmpay-bin/openwxhb','openluckyunion','/cgi-bin/mmpay-bin/unionhb/openunionhb','wishwxhb')
if a.include_message_anchors: anchors += ('dkAddMsg','processAddMsg')
if a.include_reply_anchors: anchors += ('/cgi-bin/micromsg-bin/newsendmsg','MicroMsg.NetSceneSendMsg','sendImg: args error','MicroMsg.AppMsgLogic','MicroMsg.VoiceLogic','CopyVideoTask','MicroMsg.Emoji','MicroMsg.Fav')
ui=('LuckyMoneyNewReceiveUI','LuckyMoneyNotHookReceiveUI','LuckyMoneyReceiveUI','LuckyMoneyNewDetailUI','LuckyMoneyDetailUI','LuckyMoneyBeforeDetailUI')
result={'apk_sha256':hashlib.sha256(a.apk.read_bytes()).hexdigest(),'dex':[]}
with zipfile.ZipFile(a.apk) as archive:
 for name in archive.namelist():
  if not (name.startswith('classes') and name.endswith('.dex')): continue
  data=archive.read(name)
  def u32(o): return struct.unpack_from('<I',data,o)[0]
  def uleb(o):
   value=shift=0
   while True:
    b=data[o];o+=1;value|=(b&127)<<shift
    if b<128:return value,o
    shift+=7
  strings=[]
  for i in range(u32(56)):
   o=u32(u32(60)+4*i);_,o=uleb(o);end=data.index(0,o);strings.append(data[o:end].decode('utf-8','replace'))
  types=[strings[u32(u32(68)+4*i)] for i in range(u32(64))]
  protos=[]
  for i in range(u32(72)):
   o=u32(76)+12*i;params=u32(o+8)
   args=[] if not params else [types[struct.unpack_from('<H',data,params+4+2*j)[0]] for j in range(u32(params))]
   protos.append('('+''.join(args)+')'+types[u32(o+4)])
  methods=[]
  for i in range(u32(88)):
   owner,proto,method=struct.unpack_from('<HHI',data,u32(92)+8*i)
   methods.append((types[owner],strings[method],protos[proto]))
  wanted={i:s for i,s in enumerate(strings) if any(x in s for x in anchors)}
  classes=[]
  for i in range(u32(96)):
   o=u32(100)+32*i;owner=types[u32(o)];base=u32(o+24)
   if not base:continue
   counts=[]
   for _ in range(4):n,base=uleb(base);counts.append(n)
   for _ in range(counts[0]+counts[1]):_,base=uleb(base);_,base=uleb(base)
   declared=[];hits=set()
   for count in counts[2:]:
    index=0
    for _ in range(count):
     delta,base=uleb(base);index+=delta;flags,base=uleb(base);code,base=uleb(base)
     method=methods[index];declared.append({'name':method[1],'signature':method[2],'flags':flags})
     if not code:continue
     units=u32(code+12);start=code+16
     for k in range(units):
      pos=start+2*k;opcode=data[pos]
      if opcode==0x1a and k+1<units: sid=struct.unpack_from('<H',data,pos+2)[0]
      elif opcode==0x1b and k+2<units:sid=u32(pos+2)
      else:continue
      if sid in wanted:hits.add(wanted[sid])
   selected=hits or any(owner.endswith('/'+x+';') for x in ui) or owner in ('Lcom/tencent/wcdb/database/SQLiteDatabase;','Landroid/database/sqlite/SQLiteDatabase;')
   if selected:classes.append({'class':owner,'anchors':sorted(hits),'methods':declared})
  result['dex'].append({'name':name,'classes':classes})
a.output.parent.mkdir(parents=True,exist_ok=True)
a.output.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print('PASS: read-only DEX metadata exported; anchor scan is candidate discovery, signatures require review, no host execution')
