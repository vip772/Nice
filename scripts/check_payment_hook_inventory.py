"""Inventory current fallback hooks from reviewed 3180 metadata and decoded smali.
Android framework entries are SDK declarations, not the device implementation.
"""
from pathlib import Path
import argparse,json,hashlib,re,subprocess
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--decoded',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1];ev=root/'docs/evidence/auto-redpacket'
d=json.loads((ev/'host-3180-message-candidates.json').read_text())
classes={c['class']:c for dex in d['dex'] for c in dex['classes']}
files={}
def smali(descriptor):
 rel=descriptor[1:-1]+'.smali';found=list(a.decoded.glob('smali*/'+rel))
 if len(found)!=1:raise AssertionError('Missing or ambiguous class '+descriptor)
 path=found[0];text=path.read_text();files[str(path.relative_to(a.decoded))]=hashlib.sha256(path.read_bytes()).hexdigest()
 return text
def fields(descriptor,seen=None):
 if not descriptor.startswith('L') or descriptor.startswith(('Ljava/','Landroid/')):return set()
 seen=set() if seen is None else seen
 if descriptor in seen:return set()
 seen.add(descriptor)
 text=smali(descriptor)
 own={m.group(1) for m in re.finditer(r'^\.field .*? ([^ :]+):',text,re.M)}
 parent=re.search(r'^\.super (L[^;]+;)',text,re.M)
 if parent and parent.group(1)!='Ljava/lang/Object;':own |= fields(parent.group(1),seen)
 return own
def likely(descriptor):
 f=fields(descriptor)
 return {'e','f'}<=f and bool({'h','i','m'}&f)
def params(signature):return re.findall(r'\[*L[^;]+;|\[*[ZBCSIJFD]',signature[1:signature.index(')')])
primary=[c for c in classes.values() if any('dkAddMsg' in x for x in c['anchors'])]
assert len(primary)==1 and primary[0]['class']=='Lcom/tencent/mm/plugin/messenger/foundation/a2;'
owner=primary[0];text=smali(owner['class']);assert 'dkAddMsg' in text
messages=[]
for method in owner['methods']:
 if method['name'].startswith('<'):continue
 matches=[i for i,t in enumerate(params(method['signature'])) if likely(t)]
 if matches:messages.append({'class':owner['class'],'method':method['name'],'signature':method['signature'],'payload_indexes':matches})
assert len(messages)==2 and {m['method'] for m in messages}=={'b','c'}
# Shape checks accept p0 too, but its h/i/m are not the actual content.
# The real message is in p0.a and needs explicit unwrapping before parsing.
wrapper=smali('Lcom/tencent/mm/modelbase/p0;')
assert '.field public final a:Lpc5/k4;' in wrapper
assert 'iget-object v3, v0, Lcom/tencent/mm/modelbase/p0;->a:Lpc5/k4;' in text
ui=[]
receive=('LuckyMoneyNewReceiveUI','LuckyMoneyNotHookReceiveUI','LuckyMoneyReceiveUI')
detail=('LuckyMoneyNewDetailUI','LuckyMoneyDetailUI','LuckyMoneyBeforeDetailUI')
for name in receive+detail:
 key='Lcom/tencent/mm/plugin/luckymoney/ui/'+name+';'
 c=classes.get(key)
 if not c:continue
 for method in c['methods']:
  signature=method['signature'];method_name=method['name']
  expected={'onCreate':'(Landroid/os/Bundle;)V','onResume':'()V'}
  if name in receive:expected.update({'initView':'()V','onDestroy':'()V'})
  if expected.get(method_name)==signature or (name in receive and method_name=='onSceneEnd' and len(params(signature))==4):
   ui.append({'class':key,'method':method_name,'signature':signature})
names={'insertWithOnConflict','updateWithOnConflict','delete'}
wcdb=[m for m in classes['Lcom/tencent/wcdb/database/SQLiteDatabase;']['methods'] if m['name'] in names and (m['name']=='delete' or 'Landroid/content/ContentValues;' in params(m['signature']))]
javap=subprocess.run(['javap','-classpath','/usr/lib/android-sdk/platforms/android-36/android.jar','android.database.sqlite.SQLiteDatabase'],capture_output=True,text=True,check=True).stdout
framework=[line.strip() for line in javap.splitlines() if any(' '+name+'(' in line for name in names) and (' delete(' in line or 'android.content.ContentValues' in line)]
callbacks=[{'class':'Lcom/tencent/mm/plugin/luckymoney/model/'+x+';','method':'onGYNetEnd','signature':'(ILjava/lang/String;Lorg/json/JSONObject;)V'} for x in ('n6','o6','h6','i6')]
compat_text=smali('Lcom/tencent/wcdb/compat/SQLiteDatabase;')
compat=[]
for name,signature in (('insertWithOnConflict','(Ljava/lang/String;Ljava/lang/String;Landroid/content/ContentValues;I)J'),
                       ('updateWithOnConflict','(Ljava/lang/String;Landroid/content/ContentValues;Ljava/lang/String;[Ljava/lang/String;I)I'),
                       ('delete','(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;)I')):
 assert name+signature in compat_text
 compat.append({'class':'Lcom/tencent/wcdb/compat/SQLiteDatabase;','name':name,'signature':signature})
assert 'endTransaction()V' in compat_text
transactions=[{'class':'Lcom/tencent/wcdb/compat/SQLiteDatabase;','name':'endTransaction','signature':'()V','subscriptions':['before','successful_after','failure']}]
legacy_text=smali('Lcom/tencent/wcdb/database/SQLiteDatabase;')
assert 'endTransaction()V' in legacy_text
session_text=smali('Lcom/tencent/wcdb/database/SQLiteSession;')
assert 'endTransactionUnchecked(Lcom/tencent/wcdb/support/CancellationSignal;Z)V' in session_text
assert 'invoke-direct {p0, p3, v3}, Lcom/tencent/wcdb/database/SQLiteSession;->endTransactionUnchecked' in session_text
assert 'executeSpecial(Ljava/lang/String;' in session_text
transactions.append({'class':'Lcom/tencent/wcdb/database/SQLiteSession;','name':'endTransactionUnchecked','signature':'(Lcom/tencent/wcdb/support/CancellationSignal;Z)V','subscriptions':['before','successful_after','failure'],'coverage':'API end, executeSpecial SQL commit/rollback and forced yield end; 3180 smali verified'})
transactions.append({'class':'Landroid/database/sqlite/SQLiteSession;','name':'endTransactionUnchecked','signature':'(Landroid/os/CancellationSignal;Z)V','subscriptions':['before','successful_after','failure'],'evidence':'AOSP android16-release SQLiteSession end/yield/executeSpecial source; OEM device private implementation pending'})
sql_statement=smali('Lcom/tencent/wcdb/compat/SQLiteStatement;')
assert 'execute(Lcom/tencent/wcdb/core/Handle;Landroid/os/CancellationSignal;)V' in sql_statement
assert 'beginTransactionWithListener(Landroid/database/sqlite/SQLiteTransactionListener;)V' in compat_text
compat_extra=[{'class':'Lcom/tencent/wcdb/compat/SQLiteStatement;','name':'execute','signature':'(Lcom/tencent/wcdb/core/Handle;Landroid/os/CancellationSignal;)V','subscriptions':['successful_after','failure']},
 {'class':'Lcom/tencent/wcdb/compat/SQLiteDatabase;','name':'beginTransactionWithListener','signature':'(Landroid/database/sqlite/SQLiteTransactionListener;)V','subscriptions':['before','successful_after','failure']}]
handle_text=smali('Lcom/tencent/wcdb/core/Handle;')
for argument in ('Ljava/lang/String;', 'Lcom/tencent/wcdb/winq/Statement;'):
 signature='('+argument+')Lcom/tencent/wcdb/core/PreparedStatement;'
 assert 'preparedWithMainStatement'+signature in handle_text
 compat_extra.append({'class':'Lcom/tencent/wcdb/core/Handle;','name':'preparedWithMainStatement','signature':signature,'subscriptions':['before']})
counts={'compat_sql_controls':len(compat_extra),'database_transactions':len(transactions),'ui':len(ui),'wcdb':len(wcdb),'wcdb_compat':len(compat),'android_sdk_database':len(framework),'fallback_message':len(messages),'scene_callbacks':len(callbacks)}
result={'transaction_hooks':transactions,'subscription_count_with_sdk_framework':sum(counts.values())+2*len(transactions)+15,'version':3180,'apk_sha256':d['apk_sha256'],'counts':counts,'current_fallback_total_with_sdk_framework':sum(counts.values()),'ui':ui,'wcdb':wcdb,'wcdb_compat':compat,'android_sdk_database':framework,'fallback_messages':messages,'scene_callbacks':callbacks,'files':files,'wrapper_entry':'a2.b/c; PaymentMessagePayload unwraps p0.a before content parsing','limitations':'SDK framework count is not device declaration count. Current canonical DB and exact message paths; legacy shared message observer removed. SDK declarations are not device wrapper/transaction verification. No budget sufficiency or complete installation acceptance.'}
# Production selects one database backend from PaymentDirectory.databaseType().
shared = len(ui) + len(messages) + len(callbacks)
result['selected_backend_inventory'] = {
 name: {'physical_targets': shared + 3 + 1, 'subscriptions': shared + 3 + 3 + 3}
 for name in ('wcdb', 'wcdb_compat', 'android_database')
}
result['selected_backend_inventory']['wcdb_compat']['physical_targets'] += 4
result['selected_backend_inventory']['wcdb_compat']['subscriptions'] += 10
result['compat_sql_hooks'] = compat_extra
result['candidate_union_only'] = True
(ev/'step03-hook-inventory-3180.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print('PASS: current fallback inventory '+json.dumps(counts)+' total='+str(sum(counts.values()))+'; SDK framework declarations only; device wrapper/transaction and budget acceptance pending')