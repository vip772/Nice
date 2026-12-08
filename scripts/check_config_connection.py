"""Run the production startup receiver and client transport against explicit Android IPC doubles."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
fixtures = {
'android/content/BroadcastReceiver.java': '''package android.content;
public abstract class BroadcastReceiver { private int code=1; public boolean isOrderedBroadcast(){return true;}
 public void setResultCode(int value){code=value;} public int getResultCode(){return code;}
 public abstract void onReceive(Context c,Intent i); }''',
'android/content/ComponentName.java': 'package android.content; public record ComponentName(String pkg,String name) {}',
'android/content/Intent.java': '''package android.content;
public class Intent { public static final int FLAG_GRANT_READ_URI_PERMISSION=1,FLAG_INCLUDE_STOPPED_PACKAGES=32,FLAG_RECEIVER_FOREGROUND=0x10000000;
 ComponentName target; int flags; android.os.ResultReceiver callback;
 public void setComponent(ComponentName component){target=component;} public void addFlags(int bits){flags|=bits;}
 public void putExtra(String name,android.os.ResultReceiver value){if(!name.equals("com.nice.mm.CONFIG_READY"))throw new AssertionError(name);callback=value;}
 @SuppressWarnings("unchecked") public <T> T getParcelableExtra(String name){return (T) callback;} }''',
'android/content/pm/PackageManager.java': 'package android.content.pm; public final class PackageManager { public static final int PERMISSION_GRANTED=0; }',
'android/os/Process.java': 'package android.os; public final class Process { public static int myPid(){return 101;} public static int myUid(){return 202;} }',
'android/os/Bundle.java': 'package android.os; public class Bundle {}',
'android/os/ResultReceiver.java': '''package android.os;
public class ResultReceiver { public ResultReceiver(Object handler){} protected void onReceiveResult(int code,Bundle data){}
 public void send(int code,Bundle data){onReceiveResult(code,data);} }''',
'android/content/Context.java': '''package android.content;
import com.nice.mm.runtime.config.*;
public class Context { public int permission=-1,checks,grants; public boolean denied,onlyOrdered,noReceiver,sendFailure;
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
  if(sendFailure)throw new IllegalStateException();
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
  var context=new Context();check(!ConfigConnectionReceiver.hasReadGrant(context));
  request(context,0);check(ConfigConnectionReceiver.hasReadGrant(context)&&context.checks==2&&context.grants==1);
  context.permission=-1;context.onlyOrdered=true;request(context,0);check(context.grants==2);
  context.denied=true;request(context,1);check(context.grants==3);
  context.noReceiver=true;request(context,1);check(context.grants==3);
  context.sendFailure=true;request(context,1);check(context.grants==3);
  new ConfigConnectionReceiver().onReceive(context,null);check(context.grants==3);
  System.out.println("PASS production config grant transport: process UID/URI, fixed read-only target, both delivery paths once, refusal, receiver unavailable and send failure");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='nice-connection-') as output:
    directory = Path(output)
    for name, text in fixtures.items():
        path = directory / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    sources = list(directory.rglob('*.java')) + [root / 'runtime/src/main/java/com/nice/mm/runtime/config/ConfigConnectionReceiver.java']
    subprocess.run(['javac', '--release', '17', '-d', output, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', output, 'ConnectionCheck'], check=True)
