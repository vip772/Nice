"""Verify production media reflection descriptors against supplied 3180 smali, not device behavior."""
from pathlib import Path
import argparse, hashlib, json
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--decoded',required=True,type=Path)
a=p.parse_args()
expected={
'v51/r0':['<init>(Ljava/lang/String;Ljava/lang/String;IIJLjava/lang/String;)V','<init>(Ljava/lang/String;Ljava/lang/String;IILjava/lang/Object;Ljava/lang/String;)V'],
'dx0/r':['v(Ljava/lang/String;)Ldx0/r;'],
'com/tencent/mm/plugin/msg/MsgIdTalker':['<init>(JLjava/lang/String;)V'],
'qs5/v5':['ij(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;Lb41/k7;)V'],
'com/tencent/mm/pluginsdk/model/app/k0':['k()Ljava/lang/String;','f(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;','D(Lcom/tencent/mm/opensdk/modelmsg/WXMediaMessage;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;)I','M(Ldx0/r;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[BLjava/lang/String;Ljava/lang/String;Ljava/lang/String;Lcom/tencent/mm/plugin/msg/MsgIdTalker;ZLjava/lang/String;Ljava/lang/String;)Landroid/util/Pair;'],
'v61/d1':['h(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;','u(Ljava/lang/String;IILcom/tencent/mm/storage/e9;Ljava/lang/String;)Z','b(Ljava/lang/String;)Z'],
'v61/o':['<init>(Ljava/lang/String;I)V','<init>(Ljava/lang/String;Z)V'],
'pv/p0':['ej(Lou5/x;Ljava/lang/String;Z)Ljava/lang/String;'],
'qs5/d2':['<init>()V','doInBackground([Ljava/lang/Object;)Ljava/lang/Object;','onPostExecute(Ljava/lang/Object;)V'],
's61/d3':['e(Ljava/lang/String;)V'],
'b72/h':['N(Ljava/lang/String;)Lcom/tencent/mm/storage/emotion/EmojiInfo;','v()Ljava/lang/String;','Y(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/e9;Lp95/d;I)V'],
'com/tencent/mm/plugin/emoji/model/EmojiLogic':['p(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;'],
'com/tencent/mm/feature/emoji/b0':['fj()Lb72/h;'],
'com/tencent/mm/plugin/fav/o':['sj()Ltc2/h5;'],
'com/tencent/mm/plugin/fav/ui/x5':['j(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;ZLtc2/m3;Ljava/lang/Runnable;)V'],
'tc2/h5':['H(J)Ltc2/m3;'],
'com/tencent/mm/vfs/z6':['E(Ljava/lang/String;)Ljava/io/InputStream;','j(Ljava/lang/String;)Z'],
'tc2/s2':['y(Lpc5/rq0;)Ljava/lang/String;','F0(Ltc2/m3;Z)V']}
results=[]
for cls, methods in expected.items():
 files=list(a.decoded.glob('smali*/'+cls+'.smali'))
 assert len(files)==1,(cls,files)
 text=files[0].read_text()
 declarations=[line for line in text.splitlines() if line.startswith('.method ')]
 for method in methods:
  assert any(line.endswith(' '+method) for line in declarations),(cls,method,[x for x in declarations if method.split('(')[0]+'(' in x])
 results.append({'class':cls,'methods':methods,'sha256':hashlib.sha256(files[0].read_bytes()).hexdigest()})
root=Path(__file__).resolve().parents[1]
(root/'docs/evidence/auto-redpacket/media-signatures-3180.json').write_text(json.dumps({'version':3180,'scope':'descriptor evidence only; not host behavior','classes':results},indent=2)+'\n')
print('PASS:',sum(map(len,expected.values())),'media method descriptors;',len(results),'host classes; not device acceptance')
