"""Run four production redpacket Hook installers and the full transfer root through real budgets/API102.
Host declarations, directory data and Android scheduling are explicit JVM fixtures.
No Gradle, APK, R8, native database/network execution or device acceptance.
"""
from pathlib import Path
import ast
import json
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
cache = Path('/root/.gradle/caches')
def one(pattern):
    matches = list(cache.glob(pattern))
    assert matches, pattern
    return matches[0]
deps = [Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
        Path('/tmp/nice-stage2/api102.jar'), libs/'kotlin-stdlib-2.4.0.jar',
        one('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar'),
        one('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')]

def literal_fixtures(name):
    tree = ast.parse((root/'scripts'/name).read_text())
    return next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign)
                and any(isinstance(t, ast.Name) and t.id == 'fixtures' for t in n.targets))

# Include the transaction declarations appended by the existing database behavior suite.
tree = ast.parse((root/'scripts/check_payment_database_runtime.py').read_text())
prefix = []
for node in tree.body:
    if isinstance(node, ast.With):
        break
    prefix.append(node)
namespace = {'__file__': str(root/'scripts/check_payment_database_runtime.py')}
exec(compile(ast.Module(body=prefix, type_ignores=[]), 'db_fixtures', 'exec'), namespace)
fixtures = {name: text for name, text in namespace['fixtures'].items()
            if name.startswith(('android/', 'com/tencent/'))}
fixtures.update({name: text for name, text in literal_fixtures('check_payment_message_payload.py').items()
                 if name.startswith(('pc5/', 'tn3/', 'com/tencent/'))})
fixtures['android/os/Looper.java'] = '''package android.os;
public final class Looper {
 private static final Looper MAIN=new Looper();
 private static final ThreadLocal<Boolean> ON_MAIN=ThreadLocal.withInitial(()->false);
 public static Looper getMainLooper(){return MAIN;}
 public static Looper myLooper(){return ON_MAIN.get()?MAIN:null;}
 public static void onMain(Runnable action){boolean previous=ON_MAIN.get();ON_MAIN.set(true);try{action.run();}finally{ON_MAIN.set(previous);}}
}'''
fixtures['android/os/Handler.java'] = '''package android.os;
public final class Handler {public Handler(Looper looper){}public boolean post(Runnable action){Looper.onMain(action);return true;}
 public boolean postDelayed(Runnable action,long delay){throw new AssertionError("Installation must not schedule business work");}
 public void removeCallbacks(Runnable action){}
}'''
fixtures['com/nice/mm/runtime/host/HostDirectory.java'] = '''package com.nice.mm.runtime.host;
public final class HostDirectory implements AutoCloseable {
 private final Object wrapper=new Object();private final com.tencent.wcdb.compat.SQLiteDatabase database=new com.tencent.wcdb.compat.SQLiteDatabase();
 public String account(){return "fixture-account";}public Object databaseIdentity(){return wrapper;}public Object writeDatabaseIdentity(){return database;}
 public java.util.List<String> groups(){return java.util.List.of();}public String groupForRow(String id){return "room@chatroom";}
 public String avatarUrl(String id){return "";}public String displayName(String id){return id;}public String memberDisplayName(String room,String id){return id;}
 public void close(){}
}'''
fixtures['gp0/j1.java'] = '''package gp0;public final class j1 {
 private static final com.tencent.mm.modelbase.r1 QUEUE=new com.tencent.mm.modelbase.r1();
 public static com.tencent.mm.modelbase.r1 e(){
  if(!Boolean.getBoolean("nice.transfer.message.flow"))throw new AssertionError("No network access during installation");
  return QUEUE;
 }
}'''
fixtures['com/tencent/mm/modelbase/m1.java'] = 'package com.tencent.mm.modelbase;public class m1 {}'
fixtures['com/tencent/mm/modelbase/r1.java'] = '''package com.tencent.mm.modelbase;public class r1 {
 public static final java.util.List<Object> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
 public boolean h(m1 request,int flags){
  if(!Boolean.getBoolean("nice.transfer.message.flow"))throw new AssertionError("No send during installation");
  if(flags!=0)throw new AssertionError("Native transfer queue flags");
  sent.add(request);return true;
 }
}'''
parameters = {
    'n6': 'int a,int b,String c,String d,int e,String f,String g',
    'o6': 'int a,int b,String c,String d,int e,String f',
    'h6': 'int a,int b,String c,String d,String e,String f,String g,String h,String i,String j',
    'i6': 'int a,int b,String c,String d,String e,String f,String g,String h,String i,String j',
}
for name, arguments in parameters.items():
    fixtures['com/tencent/mm/plugin/luckymoney/model/'+name+'.java'] = (
        'package com.tencent.mm.plugin.luckymoney.model;public class '+name+' extends com.tencent.mm.modelbase.m1 {'
        'public '+name+'('+arguments+'){throw new AssertionError("No scene construction during installation");}'
        'public void onGYNetEnd(int code,String text,org.json.JSONObject result){} }')

# Declare the exact UI methods from the reviewed 3180 inventory, not every optional lifecycle method.
inventory = json.loads((root/'docs/evidence/auto-redpacket/step03-hook-inventory-3180.json').read_text())
assert inventory['counts']['ui'] == 14 and inventory['counts']['fallback_message'] == 2
ui = {}
for entry in inventory['ui']:
    owner = entry['class'][1:-1]
    name, signature = entry['method'], entry['signature']
    arguments = 'android.os.Bundle state' if signature == '(Landroid/os/Bundle;)V' else (
        'int code,int type,String text,com.tencent.mm.modelbase.m1 scene' if name == 'onSceneEnd' else '')
    returns = 'boolean' if signature.endswith('Z') else 'void'
    body = 'return false;' if returns == 'boolean' else ''
    ui.setdefault(owner, []).append('public '+returns+' '+name+'('+arguments+'){'+body+'}')
for owner, methods in ui.items():
    package, name = owner.rsplit('/', 1)
    fixtures[owner+'.java'] = 'package '+package.replace('/', '.')+';public class '+name+' extends android.app.Activity {'+''.join(methods)+'}'

from payment_transfer_installation_fixtures import fixtures as transfer_fixtures
fixtures.update(transfer_fixtures(root))

java = list((root/'core/src/main/java').rglob('*.java')) + list((root/'runtime/src/main/java').rglob('*.java')) + list((root/'script-engine/src/main/java').rglob('*.java'))
kotlin = list((root/'runtime/src/main/java').rglob('*.kt'))
with tempfile.TemporaryDirectory(prefix='nice-payment-install-budget-') as tmp:
    work = Path(tmp)
    cp = ':'.join(map(str, [work, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', tmp, *map(str, kotlin), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, java)], check=True)
    sources = []
    for name, text in fixtures.items():
        path = work/'fixtures'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources.extend(root/'runtime/src/test/java/com/nice/mm/runtime'/name for name in ['PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'])
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, sources)], check=True)
    runtime_cp = str(Path('/tmp/join-json-20240303.jar')) + ':' + cp
    subprocess.run(['java', '-Dnice.install.source=' + str(Path(__file__).resolve()), '-Dnice.install.files=' + tmp,
                    '-cp', runtime_cp, 'com.nice.mm.runtime.PaymentInstallationBudgetChecks'], check=True, timeout=60)
print('PASS: four real redpacket Hook installers + full transfer root, registry, FeatureContext, RuntimeServices and budgets; explicit platform/host fixtures; no Android or device acceptance')
