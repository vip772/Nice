"""Verify reviewed host/device hook declarations and explicit payment resource budgets.
This is declaration inventory, not native hook installation or performance acceptance.
"""
from pathlib import Path
import json,hashlib
root=Path(__file__).resolve().parents[1];ev=root/'docs/evidence/auto-redpacket'
host=json.loads((ev/'step03-hook-inventory-3180.json').read_text())
framework=json.loads((ev/'device-framework-methods.json').read_text())
classes=[c for d in framework['dex'] for c in d['classes'] if c['class']=='Landroid/database/sqlite/SQLiteDatabase;']
assert len(classes)==1
names={'insertWithOnConflict','updateWithOnConflict','delete'}
db=[m for m in classes[0]['methods'] if m['name'] in names and (m['name']=='delete' or 'Landroid/content/ContentValues;' in m['signature'])]
assert len(db)==3,db
counts={k:v for k,v in host['counts'].items() if k!='android_sdk_database'}
counts['device_database']=len(db)
assert sum(counts.values())==36
for backend, inventory in host["selected_backend_inventory"].items():
 assert inventory["physical_targets"] <= 32, backend
 assert inventory["subscriptions"] <= 48, backend
base=root/'runtime/src/main/java/com/nice/mm/runtime/host/payment'
# Exact budget strings guard accidental drift; the table must be reviewed after changes.
checks={
 'PaymentResources.java':['ResourceBudget(96, 48, 8)','new ResourceScope(128, context::report, true)'],
 'PaymentMainQueue.java':['ResourceBudget(256, 128, 8)'],
 'PaymentUiResources.java':['ResourceBudget(8, 2, 8)','layouts.size() >= 32','clicked.size() >= 128'],
 'PaymentSoundResources.java':['ResourceBudget(8, 4, 8)'],
 'PaymentToastResources.java':['ResourceBudget(32, 4, 8)'],
 'PaymentNotificationResources.java':['ResourceBudget(32, 16, 8)','new SharedTasks(1, 8, 8)']}
for name,needles in checks.items():
 text=(base/name).read_text()
 for needle in needles:assert needle in text,(name,needle)
runtime=(root/'runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java').read_text()
for needle in ['new ResourceBudget(128, 64, 8)','new ResourceBudget(64, 32, 8)','new SharedTasks(2, 32, 128)']:
 assert needle in runtime,needle
result={'status':'declarations-checked-device-acceptance-pending','subscriptions':host['subscription_count_with_sdk_framework'],'version':3180,'host_apk_sha256':host['apk_sha256'],'device_framework_sha256':framework['apk_sha256'],'counts':counts,'fallback_native_targets':sum(counts.values()),'device_database_methods':db,'native_target_owner_limit':32,'component_callback_owner_limit':32,'limitations':['candidate union is 36 targets; selected backend counts are recorded in selected_backend_inventory','local layered regressions are recorded in step3/results.json; they do not execute native host installation','official installer is registered; actual native installed totals require device acceptance','no native installation, Android/R8 build or device performance acceptance'], 'adapter_source_sha256':{n:hashlib.sha256((base/n).read_bytes()).hexdigest() for n in checks}}
result['selected_backend_inventory'] = host['selected_backend_inventory']
(ev/'step02-resource-inventory.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print("PASS: reviewed candidate union", sum(counts.values()), "targets /", result["subscriptions"], "subscriptions (not installed together); selected backends:", json.dumps(result["selected_backend_inventory"], sort_keys=True), "; declarations checked; official installer registered; native installation and performance pending")
