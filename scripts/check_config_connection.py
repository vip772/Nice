"""Run the production startup receiver against controlled Android IPC boundaries; no APK build."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/content/BroadcastReceiver.java': 'package android.content; public abstract class BroadcastReceiver { public int code=-1; public boolean isOrderedBroadcast(){return true;} public void setResultCode(int code){this.code=code;} public abstract void onReceive(Context c, Intent i); }',
'android/content/Intent.java': '''package android.content;
public class Intent { public static final int FLAG_GRANT_READ_URI_PERMISSION=1;
 public android.os.ResultReceiver callback; public <T> T getParcelableExtra(String name) { return (T) callback; } }''',
'android/content/pm/PackageManager.java': 'package android.content.pm; public final class PackageManager { public static final int PERMISSION_GRANTED=0; }',
'android/os/Process.java': 'package android.os; public final class Process { public static int myPid(){return 101;} public static int myUid(){return 202;} }',
'android/content/Context.java': '''package android.content;
public class Context { public String target; public Object uri; public int flags, calls; public boolean fail;
 public int permission=-1,checks;
 public int checkUriPermission(Object uri,int pid,int uid,int flags) {
  if(uri!=com.nice.mm.runtime.config.ConfigStore.URI||pid!=101||uid!=202||flags!=1)throw new AssertionError("Wrong permission scope");
  checks++;return permission;
 }
 public void grantUriPermission(String target,Object uri,int flags) { calls++; this.target=target;this.uri=uri;this.flags=flags;
 if(fail)throw new SecurityException(); } }''',
'android/os/ResultReceiver.java': '''package android.os; public class ResultReceiver { public int result=-1,calls;
 public void send(int code,Object bundle) { result=code; calls++; } }''',
'com/nice/mm/runtime/config/ConfigStore.java': 'package com.nice.mm.runtime.config; public final class ConfigStore { public static final Object URI=new Object(); }',
'ConnectionCheck.java': '''import android.content.*; import android.os.*; import com.nice.mm.runtime.config.*;
public class ConnectionCheck { static void check(boolean value) { if(!value)throw new AssertionError(); }
 public static void main(String[] args) {
 var receiver=new ConfigConnectionReceiver(); var context=new Context(); var intent=new Intent(); intent.callback=new ResultReceiver();
 var loads=new java.util.concurrent.atomic.AtomicInteger();
 check(!ConfigConnectionReceiver.connectIfGranted(context,()->{loads.incrementAndGet();return true;}));
 check(loads.get()==0 && context.checks==1 && context.calls==0);
 context.permission=0;
 check(ConfigConnectionReceiver.connectIfGranted(context,()->{loads.incrementAndGet();return true;}));
 check(loads.get()==1 && context.checks==2 && context.calls==0);
 check(!ConfigConnectionReceiver.connectIfGranted(context,()->{loads.incrementAndGet();return false;}));
 check(loads.get()==2 && context.checks==3 && context.calls==0);
 receiver.onReceive(context,intent);
 check(context.calls==1 && context.target.equals("com.tencent.mm") && context.uri==ConfigStore.URI && context.flags==1);
 check(intent.callback.calls==1 && intent.callback.result==0 && receiver.code==0);
 context.fail=true; receiver.onReceive(context,intent); check(intent.callback.calls==2 && intent.callback.result==1 && receiver.code==1);
 receiver.onReceive(context,null); check(context.calls==2);
 intent.callback=null; context.fail=false; receiver.onReceive(context,intent); check(context.calls==3);
 System.out.println("PASS: production configuration handshake: existing read-grant fast path, absent/revoked grant and failed-connect fallback, fixed host/URI/read-only grant, success/failure reply, null intent and missing callback");
 } }'''
}
with tempfile.TemporaryDirectory(prefix='nice-connection-') as output:
    directory = Path(output)
    for name, text in fixtures.items():
        path = directory/name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text)
    sources = list(directory.rglob('*.java')) + [root/'runtime/src/main/java/com/nice/mm/runtime/config/ConfigConnectionReceiver.java']
    subprocess.run(['javac','--release','17','-d',output,*map(str,sources)],check=True)
    subprocess.run(['java','-cp',output,'ConnectionCheck'],check=True)

host = (root/'runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java').read_text().split('private void connectConfiguration()',1)[1].split('private void installSettingsEntry()',1)[0]
assert host.index('ConfigConnectionReceiver.connectIfGranted(context, this::refresh)') < host.index('context.sendOrderedBroadcast')
assert 'if (result == 0) refresh();' in host and 'AtomicBoolean delivered' in host
print('PASS caller source wiring: granted startup precedes broadcast; original one-shot grant/reply fallback retained')
