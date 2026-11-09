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
'android/content/Context.java': '''package android.content;
public class Context { public String target; public Object uri; public int flags, calls; public boolean fail;
 public void grantUriPermission(String target,Object uri,int flags) { calls++; this.target=target;this.uri=uri;this.flags=flags;
 if(fail)throw new SecurityException(); } }''',
'android/os/ResultReceiver.java': '''package android.os; public class ResultReceiver { public int result=-1,calls;
 public void send(int code,Object bundle) { result=code; calls++; } }''',
'com/nice/mm/runtime/config/ConfigStore.java': 'package com.nice.mm.runtime.config; public final class ConfigStore { public static final Object URI=new Object(); }',
'ConnectionCheck.java': '''import android.content.*; import android.os.*; import com.nice.mm.runtime.config.*;
public class ConnectionCheck { static void check(boolean value) { if(!value)throw new AssertionError(); }
 public static void main(String[] args) {
 var receiver=new ConfigConnectionReceiver(); var context=new Context(); var intent=new Intent(); intent.callback=new ResultReceiver();
 receiver.onReceive(context,intent);
 check(context.calls==1 && context.target.equals("com.tencent.mm") && context.uri==ConfigStore.URI && context.flags==1);
 check(intent.callback.calls==1 && intent.callback.result==0 && receiver.code==0);
 context.fail=true; receiver.onReceive(context,intent); check(intent.callback.calls==2 && intent.callback.result==1 && receiver.code==1);
 receiver.onReceive(context,null); check(context.calls==2);
 intent.callback=null; context.fail=false; receiver.onReceive(context,intent); check(context.calls==3);
 System.out.println("PASS: production configuration handshake: fixed host/URI/read-only grant, success/failure reply, null intent and missing callback");
 } }'''
}
with tempfile.TemporaryDirectory(prefix='nice-connection-') as output:
    directory = Path(output)
    for name, text in fixtures.items():
        path = directory/name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text)
    sources = list(directory.rglob('*.java')) + [root/'runtime/src/main/java/com/nice/mm/runtime/config/ConfigConnectionReceiver.java']
    subprocess.run(['javac','--release','17','-d',output,*map(str,sources)],check=True)
    subprocess.run(['java','-cp',output,'ConnectionCheck'],check=True)
