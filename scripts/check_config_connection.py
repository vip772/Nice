"""Run the production startup receiver and client transport against explicit Android IPC doubles."""
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
android = '{http://schemas.android.com/apk/res/android}'
manifest = ET.parse(root / 'runtime/src/main/AndroidManifest.xml')
updates = [r for r in manifest.findall('application/receiver')
           if r.get(android + 'name') == 'com.nice.mm.runtime.config.ConfigUpdateReceiver']
assert len(updates) == 1 and updates[0].get(android + 'exported') == 'false'
assert [a.get(android + 'name') for a in updates[0].findall('intent-filter/action')] == ['android.intent.action.MY_PACKAGE_REPLACED']
fixtures = {
'android/content/BroadcastReceiver.java': '''package android.content;
public abstract class BroadcastReceiver { private int code=1; public boolean isOrderedBroadcast(){return true;}
 public void setResultCode(int value){code=value;} public int getResultCode(){return code;}
 public abstract void onReceive(Context c,Intent i); }''',
'android/content/ComponentName.java': 'package android.content; public record ComponentName(String pkg,String name) {}',
'android/content/Intent.java': '''package android.content;
public class Intent { public static final int FLAG_GRANT_READ_URI_PERMISSION=1,FLAG_INCLUDE_STOPPED_PACKAGES=32,FLAG_RECEIVER_FOREGROUND=0x10000000;
 public static final String ACTION_MY_PACKAGE_REPLACED="android.intent.action.MY_PACKAGE_REPLACED";
 public String action; public String getAction(){return action;}
 ComponentName target; int flags; android.os.ResultReceiver callback;
 public void setComponent(ComponentName component){target=component;} public void addFlags(int bits){flags|=bits;}
 public void putExtra(String name,android.os.ResultReceiver value){if(!name.equals("com.nice.mm.CONFIG_READY"))throw new AssertionError(name);callback=value;}
 @SuppressWarnings("unchecked") public <T> T getParcelableExtra(String name){return (T) callback;} }''',
'android/content/pm/PackageManager.java': 'package android.content.pm; public final class PackageManager { public static final int PERMISSION_GRANTED=0; }',
'android/os/Process.java': 'package android.os; public final class Process { public static int myPid(){return 101;} public static int myUid(){return 202;} }',
'android/os/Bundle.java': '''package android.os; public class Bundle {
 public boolean ok;
 public boolean getBoolean(String key,boolean fallback){if(!key.equals("ok")||fallback)throw new AssertionError();return ok;}
}''',
'android/content/ContentResolver.java': '''package android.content;
import android.os.Bundle; import com.nice.mm.runtime.config.ConfigStore;
public class ContentResolver {
 public int calls; public boolean hidden; public Bundle response;
 public Bundle call(Object uri,String method,String arg,Bundle extras){
  if(uri!=ConfigStore.URI||!"connect".equals(method)||arg!=null||extras!=null)throw new AssertionError("wrong provider request");
  calls++; if(hidden)throw new IllegalArgumentException("unavailable"); return response;
 }
}''',
'android/os/ResultReceiver.java': '''package android.os;
public class ResultReceiver { public ResultReceiver(Object handler){} protected void onReceiveResult(int code,Bundle data){}
 public void send(int code,Bundle data){onReceiveResult(code,data);} }''',
'android/content/Context.java': '''package android.content;
import com.nice.mm.runtime.config.*;
public class Context {
 public final ContentResolver resolver=new ContentResolver();
 public ContentResolver getContentResolver(){return resolver;}
 public int permission=-1,checks,grants,broadcasts; public boolean denied,onlyOrdered,noReceiver,sendFailure;
 public int checkUriPermission(Object uri,int pid,int uid,int flags) {
  if(uri!=ConfigStore.URI||pid!=101||uid!=202||flags!=1)throw new AssertionError("Wrong permission scope");
  checks++;return permission;
 }
 public void grantUriPermission(String target,Object uri,int flags) {
  if(!target.equals("com.tencent.mm")||uri!=ConfigStore.URI||flags!=1)throw new AssertionError("Wrong grant scope");
  grants++;if(denied)throw new SecurityException();permission=0;
 }
 public void sendOrderedBroadcast(Intent intent,String permission,BroadcastReceiver complete,Object handler,int initial,String data,android.os.Bundle extras){
  if(!intent.target.equals(new ComponentName("com.nice.mm","com.nice.mm.runtime.config.ConfigConnectionReceiver"))
          ||intent.flags!=(Intent.FLAG_INCLUDE_STOPPED_PACKAGES|Intent.FLAG_RECEIVER_FOREGROUND)||initial!=1)throw new AssertionError("Wrong transport");
  broadcasts++; if(sendFailure)throw new IllegalStateException();
  ConfigConnectionReceiver receiver=new ConfigConnectionReceiver();
  if(onlyOrdered)intent.callback=null;
  if(!noReceiver)receiver.onReceive(this,intent);
  complete.setResultCode(noReceiver?initial:receiver.getResultCode());complete.onReceive(this,intent);
 }
}''',
'com/nice/mm/runtime/config/ConfigStore.java': 'package com.nice.mm.runtime.config; public final class ConfigStore { public static final Object URI=new Object(); }',
'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;
public final class ReceiverTransport { public static android.os.ResultReceiver remote(android.os.ResultReceiver local){return local;} }''',
'ConnectionCheck.java': '''import android.content.*; import com.nice.mm.runtime.config.*;
public class ConnectionCheck {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static void request(Context context,int expected){
  var replies=new java.util.ArrayList<Integer>();ConfigConnectionReceiver.requestReadGrant(context,replies::add);
  check(replies.equals(java.util.List.of(expected)));
 }
 public static void main(String[] args){
  var direct=new Context();direct.noReceiver=true;
  direct.resolver.response=new android.os.Bundle();direct.resolver.response.ok=true;
  request(direct,0);check(direct.resolver.calls==1&&direct.broadcasts==0);
  direct.resolver.response.ok=false;request(direct,1);check(direct.broadcasts==1);
  direct.resolver.hidden=true;direct.noReceiver=false;request(direct,0);
  check(direct.resolver.calls==3&&direct.broadcasts==2&&direct.grants==1);
  var update=new ConfigUpdateReceiver();var replaced=new Intent();var owner=new Context();
  update.onReceive(owner,null);update.onReceive(owner,replaced);check(owner.grants==0);
  replaced.action=Intent.ACTION_MY_PACKAGE_REPLACED;update.onReceive(owner,replaced);
  check(owner.grants==1&&owner.broadcasts==0&&owner.resolver.calls==0);
  owner.denied=true;update.onReceive(owner,replaced);check(owner.grants==2);
  var context=new Context();check(!ConfigConnectionReceiver.hasReadGrant(context));
  request(context,0);check(ConfigConnectionReceiver.hasReadGrant(context)&&context.checks==2&&context.grants==1);
  context.permission=-1;context.onlyOrdered=true;request(context,0);check(context.grants==2);
  context.denied=true;request(context,1);check(context.grants==3);
  context.noReceiver=true;request(context,1);check(context.grants==3);
  context.sendFailure=true;request(context,1);check(context.grants==3);
  new ConfigConnectionReceiver().onReceive(context,null);check(context.grants==3);
  System.out.println("PASS production config grant transport: update, direct provider, hidden provider, process UID/URI, fixed read-only target, both delivery paths once, refusal, receiver unavailable and send failure");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='nice-connection-') as output:
    directory = Path(output)
    for name, text in fixtures.items():
        path = directory / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    sources = list(directory.rglob('*.java')) + [root / 'runtime/src/main/java/com/nice/mm/runtime/config' / name
             for name in ('ConfigConnectionReceiver.java', 'ConfigUpdateReceiver.java')]
    subprocess.run(['javac', '--release', '17', '-d', output, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', output, 'ConnectionCheck'], check=True)
