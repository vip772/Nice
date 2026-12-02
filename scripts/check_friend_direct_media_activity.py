#!/usr/bin/env python3
"""Compile and exercise the production FriendDirect media Activity against Android doubles.

No Gradle/APK/device is involved. The focused harness covers chooser contract, cancel/failure,
selected FD handoff ordering, and an FD arriving after Activity destruction.
"""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ACTIVITY = ROOT / 'app/src/main/java/com/nice/mm/FriendDirectMediaActivity.kt'
JAVA = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config'
CORE = ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle'
APP = ROOT / 'app/src/main/java/com/nice/mm'

FIXTURES = {
'android/R.java': '''package android; public final class R {public static final class color {public static final int transparent=0;}}''',
'android/os/Parcelable.java': '''package android.os; public interface Parcelable {interface Creator<T>{T createFromParcel(Parcel parcel);}}''',
'android/os/Parcel.java': '''package android.os; public final class Parcel {private Object value;private Parcel(){} public static Parcel obtain(){return new Parcel();}public void write(Object v){value=v;}public Object read(){return value;}public void setDataPosition(int p){}public void recycle(){}}''',
'android/os/RemoteException.java': '''package android.os; public class RemoteException extends Exception {public RemoteException(){}}''',
'android/os/IBinder.java': '''package android.os; public interface IBinder {interface DeathRecipient{void binderDied();}void linkToDeath(DeathRecipient d,int flags)throws RemoteException;boolean unlinkToDeath(DeathRecipient d,int flags);boolean isBinderAlive();}''',
'android/os/Binder.java': '''package android.os; public class Binder implements IBinder {private volatile boolean alive=true;public void linkToDeath(DeathRecipient d,int flags)throws RemoteException{if(!alive)throw new RemoteException();}public boolean unlinkToDeath(DeathRecipient d,int flags){return true;}public boolean isBinderAlive(){return alive;}public void kill(){alive=false;}}''',
'android/os/Looper.java': '''package android.os; public final class Looper {private static final Looper MAIN=new Looper();private static volatile Thread thread;public static Looper getMainLooper(){return MAIN;}static void setMainThread(Thread value){thread=value;}public static Looper myLooper(){return Thread.currentThread()==thread?MAIN:null;}}''',
'android/os/Handler.java': '''package android.os; public class Handler {private static final java.util.concurrent.ExecutorService MAIN=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"FixtureMain");t.setDaemon(true);Looper.setMainThread(t);return t;});public Handler(Looper l){}public boolean post(Runnable r){MAIN.execute(r);return true;}public void removeCallbacksAndMessages(Object token){}public static void runSync(Runnable r){if(Looper.myLooper()==Looper.getMainLooper()){r.run();return;}try{MAIN.submit(r).get(5,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){throw new RuntimeException(e);}}}''',
'android/os/Bundle.java': '''package android.os; public class Bundle implements Parcelable {private final java.util.Map<String,Object> values=new java.util.HashMap<>();public void putBinder(String k,IBinder v){values.put(k,v);}public IBinder getBinder(String k){return (IBinder)values.get(k);}public <T extends Parcelable>T getParcelable(String k){return (T)values.get(k);}public void putParcelable(String k,Parcelable v){values.put(k,v);}public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){return getInt(k,0);}public int getInt(String k,int f){Object v=values.get(k);return v instanceof Integer?(Integer)v:f;}public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public boolean containsKey(String k){return values.containsKey(k);}}''',
'android/os/ResultReceiver.java': '''package android.os; public class ResultReceiver implements Parcelable {private final Handler handler;public ResultReceiver(Handler h){handler=h;}public void send(int code,Bundle data){if(handler==null)onReceiveResult(code,data);else handler.post(()->onReceiveResult(code,data));}protected void onReceiveResult(int code,Bundle data){}public void writeToParcel(Parcel p,int flags){p.write(this);}public static final Parcelable.Creator<ResultReceiver> CREATOR=p->(ResultReceiver)p.read();}''',
'android/os/ParcelFileDescriptor.java': '''package android.os; public class ParcelFileDescriptor implements Parcelable,AutoCloseable {private final java.util.concurrent.CountDownLatch closed=new java.util.concurrent.CountDownLatch(1);public void close()throws java.io.IOException{closed.countDown();}public boolean isClosed(){return closed.getCount()==0;}public boolean awaitClosed(long ms)throws InterruptedException{return closed.await(ms,java.util.concurrent.TimeUnit.MILLISECONDS);}}''',
'android/content/ClipData.java': '''package android.content; public class ClipData {private final Item[] items;public ClipData(Item... v){items=v;}public int getItemCount(){return items.length;}public Item getItemAt(int i){return items[i];}public static class Item {private final android.net.Uri uri;public Item(android.net.Uri u){uri=u;}public android.net.Uri getUri(){return uri;}}}''',
'android/net/Uri.java': '''package android.net; public final class Uri {private final String value;public Uri(String v){value=v;}public String toString(){return value;}}''',
'android/content/Intent.java': '''package android.content; import android.os.*;import android.net.Uri;public class Intent {public static final String ACTION_OPEN_DOCUMENT="android.intent.action.OPEN_DOCUMENT",CATEGORY_OPENABLE="android.intent.category.OPENABLE",EXTRA_ALLOW_MULTIPLE="android.intent.extra.ALLOW_MULTIPLE";public static final int FLAG_GRANT_READ_URI_PERMISSION=1;private final String action;private Bundle extras;private Uri data;private ClipData clip;private String type;private final java.util.Set<String> categories=new java.util.HashSet<>();private int flags;public Intent(){action=null;}public Intent(String a){action=a;}public String getAction(){return action;}public Intent addCategory(String c){categories.add(c);return this;}public boolean hasCategory(String c){return categories.contains(c);}public Intent setType(String v){type=v;return this;}public String getType(){return type;}public Intent putExtra(String k,boolean v){if(extras==null)extras=new Bundle();extras.putInt(k,v?1:0);return this;}public Intent putExtra(String k,int v){if(extras==null)extras=new Bundle();extras.putInt(k,v);return this;}public Intent putExtra(String k,String v){if(extras==null)extras=new Bundle();extras.putString(k,v);return this;}public Intent putExtra(String k,Parcelable v){if(extras==null)extras=new Bundle();extras.putParcelable(k,v);return this;}public int getIntExtra(String k,int d){return extras==null?d:extras.getInt(k,d);}public <T extends Parcelable>T getParcelableExtra(String k){return extras==null?null:extras.getParcelable(k);}public Intent putExtras(Bundle b){extras=b;return this;}public Bundle getExtras(){return extras;}public Intent addFlags(int f){flags|=f;return this;}public int getFlags(){return flags;}public boolean getBooleanExtra(String k,boolean d){int v=getIntExtra(k,d?1:0);return v!=0;}public Uri getData(){return data;}public Intent setData(Uri v){data=v;return this;}public ClipData getClipData(){return clip;}public Intent setClipData(ClipData v){clip=v;return this;}}''',
'android/content/ContentResolver.java': '''package android.content;import android.net.Uri;import android.os.ParcelFileDescriptor;public class ContentResolver {public interface Open {ParcelFileDescriptor open(Uri uri)throws Exception;}public volatile Open open;public volatile String mime="image/jpeg";public volatile boolean failOpen,returnNull;public ParcelFileDescriptor openFileDescriptor(Uri uri,String mode)throws java.io.FileNotFoundException{if(failOpen)throw new java.io.FileNotFoundException("fixture provider failure");if(returnNull)return null;try{return open.open(uri);}catch(java.io.FileNotFoundException e){throw e;}catch(Exception e){throw new java.io.FileNotFoundException(e.toString());}}public String getType(Uri uri){return mime;}}''',
'android/content/Context.java': '''package android.content; public class Context {private final ContentResolver resolver=new ContentResolver();public ContentResolver getContentResolver(){return resolver;}public Context getApplicationContext(){return this;}}''',
'android/view/Window.java': '''package android.view; public class Window {public void setBackgroundDrawableResource(int id){}}''',
'android/view/View.java': '''package android.view; public class View {private final android.content.Context context;public View(android.content.Context c){context=c;}public void setBackgroundColor(int c){}}''',
'android/graphics/Color.java': '''package android.graphics;public final class Color {public static final int TRANSPARENT=0;}''',
'android/app/Activity.java': '''package android.app;import android.content.*;import android.os.*;import android.view.*;public class Activity extends Context {public static final int RESULT_OK=-1;private Intent intent;private final Window window=new Window();private volatile boolean finishing,destroyed;private int finishCount;private Intent launched;private int request;public boolean failPickerStart;public void setIntent(Intent i){intent=i;}public Intent getIntent(){return intent;}public Window getWindow(){return window;}public void setContentView(View v){}public void startActivityForResult(Intent i,int r){if(failPickerStart)throw new IllegalStateException("picker launch rejected");launched=i;request=r;}public Intent launched(){return launched;}public int request(){return request;}public void finish(){finishCount++;finishing=true;}public void finishAndRemoveTask(){finish();}public int finishCount(){return finishCount;}public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public boolean isTaskRoot(){return false;}public void markDestroyed(){destroyed=true;}protected void onCreate(Bundle b){}protected void onActivityResult(int r,int c,Intent d){}protected void onDestroy(){}protected void onResume(){}}''',
}

DRIVER = r'''package com.nice.mm;
import android.app.Activity;import android.content.*;import android.net.Uri;import android.os.*;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;
public final class FriendDirectMediaActivityChecks {
 private static final int READY=1,SELECTED=2,CANCELLED=3,FAILED=4,DISMISS=5,REQUEST=7001;
 private static void invoke(Object target,String name,Class<?>[] types,Object...args)throws Exception{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(target,args);}
 private static final class Events extends ResultReceiver {final List<Integer> codes=new CopyOnWriteArrayList<>();final CountDownLatch ready=new CountDownLatch(1),done=new CountDownLatch(1);volatile Bundle selected;volatile Activity activity;volatile ParcelFileDescriptor file;volatile boolean sawFileOpen,sawBeforeFinish,throwOnSelect;Events(){super(new Handler(Looper.getMainLooper()));}@Override public void send(int code,Bundle data){if(code==SELECTED){ParcelFileDescriptor sent=data.getParcelable("fd");sawFileOpen=sent!=null&&!sent.isClosed();sawBeforeFinish=activity!=null&&!activity.isFinishing();if(throwOnSelect)throw new IllegalStateException("stale receiver");}super.send(code,data);}protected void onReceiveResult(int code,Bundle data){codes.add(code);if(code==READY)ready.countDown();if(code==SELECTED){selected=data;file=data.getParcelable("fd");done.countDown();}else if(code==CANCELLED||code==FAILED)done.countDown();}}
 private static FriendDirectMediaActivity launch(Events events,int kind)throws Exception{FriendDirectMediaActivity a=new FriendDirectMediaActivity();events.activity=a;Bundle b=new Bundle();b.putBinder("com.nice.mm.HOST_SESSION",new Binder());b.putParcelable("com.nice.mm.FRIEND_DIRECT_MEDIA_REPLY",events);Intent i=new Intent().putExtras(b).putExtra("com.nice.mm.FRIEND_DIRECT_MEDIA_KIND",kind);a.setIntent(i);Handler.runSync(()->{try{invoke(a,"onCreate",new Class[]{Bundle.class},new Bundle());}catch(Exception e){throw new RuntimeException(e);}});if(!events.ready.await(2,TimeUnit.SECONDS))throw new AssertionError("READY missing");if(events.codes.isEmpty())throw new AssertionError("READY missing");if(events.codes.get(0)!=READY)throw new AssertionError("READY must be first");Intent picker=a.launched();if(picker==null||!Intent.ACTION_OPEN_DOCUMENT.equals(picker.getAction())||!picker.hasCategory(Intent.CATEGORY_OPENABLE)||picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,true))throw new AssertionError("Chooser must be one openable document");String expected=kind==1?"image/*":"video/*";if(!expected.equals(picker.getType()))throw new AssertionError("wrong chooser MIME "+picker.getType());return a;}
 private static void result(FriendDirectMediaActivity a,int code,Intent data)throws Exception{Handler.runSync(()->{try{invoke(a,"onActivityResult",new Class[]{int.class,int.class,Intent.class},REQUEST,code,data);}catch(Exception e){throw new RuntimeException(e);}});}
 private static void destroy(FriendDirectMediaActivity a)throws Exception{Handler.runSync(()->{a.finish();a.markDestroyed();try{invoke(a,"onDestroy",new Class[]{});}catch(Exception e){throw new RuntimeException(e);}});}
 private static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 public static void main(String[]args)throws Exception{
  Events cancel=new Events();FriendDirectMediaActivity c=launch(cancel,1);result(c,0,null);check(cancel.done.await(2,TimeUnit.SECONDS),"cancel result timed out");check(cancel.codes.equals(List.of(READY,CANCELLED)),"cancel not delivered once: "+cancel.codes);check(c.finishCount()==1,"cancel finish count");destroy(c);check(cancel.codes.equals(List.of(READY,CANCELLED)),"destroy duplicated cancel");
  Events badMime=new Events();FriendDirectMediaActivity f=launch(badMime,1);ParcelFileDescriptor bad=new ParcelFileDescriptor();f.getContentResolver().open=uri->bad;f.getContentResolver().mime="video/mp4";result(f,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/wrong")));check(badMime.done.await(3,TimeUnit.SECONDS),"failed result timed out");check(badMime.codes.equals(List.of(READY,FAILED)),"wrong-kind MIME must fail: "+badMime.codes);check(bad.isClosed(),"failed MIME descriptor leaked");destroy(f);
  Events providerThrow=new Events();FriendDirectMediaActivity pf=launch(providerThrow,1);pf.getContentResolver().failOpen=true;result(pf,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/provider-throws")));check(providerThrow.done.await(3,TimeUnit.SECONDS),"provider throw timed out");check(providerThrow.codes.equals(List.of(READY,FAILED))&&pf.finishCount()==1,"Provider open exception returns one FAILED and finishes once");destroy(pf);
   Events providerNull=new Events();FriendDirectMediaActivity pn=launch(providerNull,2);pn.getContentResolver().returnNull=true;result(pn,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/provider-null")));check(providerNull.done.await(3,TimeUnit.SECONDS),"provider null timed out");check(providerNull.codes.equals(List.of(READY,FAILED))&&pn.finishCount()==1,"Provider null descriptor returns one FAILED and finishes once");destroy(pn);
   Events launchFailed=new Events();FriendDirectMediaActivity lf=new FriendDirectMediaActivity();launchFailed.activity=lf;lf.failPickerStart=true;Bundle launchData=new Bundle();launchData.putBinder("com.nice.mm.HOST_SESSION",new Binder());launchData.putParcelable("com.nice.mm.FRIEND_DIRECT_MEDIA_REPLY",launchFailed);lf.setIntent(new Intent().putExtras(launchData).putExtra("com.nice.mm.FRIEND_DIRECT_MEDIA_KIND",1));Handler.runSync(()->{try{invoke(lf,"onCreate",new Class[]{Bundle.class},new Bundle());}catch(Exception error){throw new RuntimeException(error);}});check(launchFailed.ready.await(2,TimeUnit.SECONDS)&&launchFailed.done.await(2,TimeUnit.SECONDS),"launch failure result timed out");check(launchFailed.codes.equals(List.of(READY,FAILED))&&lf.finishCount()==1,"Chooser launch rejection returns one FAILED and finishes once");destroy(lf);
   Events reopened=new Events();FriendDirectMediaActivity reopenedActivity=launch(reopened,1);result(reopenedActivity,0,null);check(reopened.done.await(2,TimeUnit.SECONDS)&&reopened.codes.equals(List.of(READY,CANCELLED)),"TaskOwner capacity reopens after failed open/launch activities destroy");destroy(reopenedActivity);
   Events good=new Events();FriendDirectMediaActivity s=launch(good,1);ParcelFileDescriptor selected=new ParcelFileDescriptor();s.getContentResolver().open=uri->selected;s.getContentResolver().mime="image/jpeg";result(s,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/image")));check(good.done.await(3,TimeUnit.SECONDS),"selected result timed out");check(good.codes.equals(List.of(READY,SELECTED)),"selected result mismatch: "+good.codes);check(good.sawFileOpen&&good.sawBeforeFinish,"FD send must occur before local close and finish");check(selected.isClosed(),"local selected PFD not closed after send");check(good.selected.getInt("kind")==1&&"image/jpeg".equals(good.selected.getString("mime")),"selected payload mismatch");destroy(s);
  Events late=new Events();FriendDirectMediaActivity l=launch(late,2);CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);ParcelFileDescriptor lateFd=new ParcelFileDescriptor();l.getContentResolver().open=uri->{entered.countDown();boolean interrupted=false;for(;;)try{release.await();break;}catch(InterruptedException e){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();return lateFd;};l.getContentResolver().mime="video/mp4";result(l,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/late")));check(entered.await(2,TimeUnit.SECONDS),"worker did not open descriptor");destroy(l);release.countDown();check(lateFd.awaitClosed(3_000),"late descriptor leaked after Activity destruction");check(late.done.await(2,TimeUnit.SECONDS),"destroy cancellation result timed out");check(late.codes.equals(List.of(READY,CANCELLED)),"destroy sends cancellation once and late worker cannot select: "+late.codes);
  Events stale=new Events();FriendDirectMediaActivity st=launch(stale,1);ParcelFileDescriptor staleFd=new ParcelFileDescriptor();st.getContentResolver().open=uri->staleFd;st.getContentResolver().mime="image/png";stale.throwOnSelect=true;result(st,Activity.RESULT_OK,new Intent().setData(new Uri("content://fixture/stale")));check(staleFd.awaitClosed(3_000),"send exception leaked local descriptor");check(stale.codes.equals(List.of(READY)),"failed Binder send must not deliver a result");destroy(st);
  System.out.println("PASS production FriendDirectMediaActivity: single-openable image/video chooser; cancel/open-throw/open-null/launch-failure results; MIME rejection closes PFD; SELECTED send-before-local-close/finish; receiver-send exception and late post-destroy FD cleanup");
 }
}'''


def write_sources(base: Path) -> list[Path]:
    paths = []
    for relative, content in FIXTURES.items():
        path = base / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        paths.append(path)
    driver = base / 'com/nice/mm/FriendDirectMediaActivityChecks.java'
    driver.parent.mkdir(parents=True, exist_ok=True)
    driver.write_text(DRIVER)
    paths.append(driver)
    return paths


def main():
    compiler_names = (
        'kotlin-stdlib-2.4.0.jar', 'kotlin-compiler-embeddable-2.4.0.jar',
        'kotlin-build-tools-api-2.4.0.jar', 'kotlin-script-runtime-2.4.0.jar',
        'kotlin-daemon-embeddable-2.4.0.jar', 'kotlin-reflect-1.6.10.jar',
        'kotlinx-coroutines-core-jvm-1.8.0.jar', 'annotations-23.0.0.jar',
    )
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, help='retain sources, class files, stage logs and result.json here')
    args = parser.parse_args()
    compiler_libs = [Path('/tmp/pl-kotlin-libs') / name for name in compiler_names]
    missing = [str(path) for path in compiler_libs if not path.is_file()]
    if missing:
        raise SystemExit('Required Kotlin compiler jars are missing: ' + ', '.join(missing))
    stdlib = compiler_libs[0]

    def run(work: Path):
        work.mkdir(parents=True, exist_ok=True)
        if any(work.iterdir()):
            raise SystemExit(f'Use an empty work directory: {work}')
        sources = work / 'sources'
        classes = work / 'classes'
        sources.mkdir(); classes.mkdir()
        stubs = write_sources(sources)
        production_java = [
            CORE / 'SharedTasks.java', CORE / 'TaskOwner.java', APP / 'HostSession.java',
            JAVA / 'ReceiverTransport.java', JAVA / 'FriendDirectMediaProtocol.java',
        ]
        result = {'returncode': None, 'work': str(work.resolve()), 'stages': {}, 'gradle': False,
                  'apk': False, 'device': False,
                  'boundary': 'Production Activity/TaskOwner and explicit JVM doubles; not Android Binder parcel semantics, provider behavior, or device UI'}

        def execute(stage: str, command: list[str], timeout: int = 120):
            log_path = work / (stage + '.log')
            try:
                with log_path.open('w') as output:
                    completed = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
                code = completed.returncode
            except subprocess.TimeoutExpired:
                code = 124
            result['stages'][stage] = {'returncode': code, 'log': str(log_path)}
            if code:
                result['returncode'] = code
                (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
                print(log_path.read_text()[-12000:], flush=True)
                raise SystemExit(code)
            print('PASS ' + stage + '; log=' + str(log_path), flush=True)

        execute('compile-platform', ['javac', '--release', '17', '-encoding', 'UTF-8', '-d', str(classes),
                                     *map(str, stubs[:-1]), *map(str, production_java)])
        cp = f'{classes}:{stdlib}'
        execute('compile-activity', ['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler_libs)),
                                     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                                     '-jvm-target', '17', '-classpath', cp, '-d', str(classes), str(ACTIVITY)])
        execute('compile-driver', ['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', cp,
                                   '-d', str(classes), str(stubs[-1])])
        execute('runtime', ['java', '-ea', '-cp', cp, 'com.nice.mm.FriendDirectMediaActivityChecks'], timeout=20)
        result['returncode'] = 0
        (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        print('PASS focused production Activity compile/JVM behavior checks; evidence=' + str(work.resolve()) +
              '; Android Binder parcel semantics, provider behavior and device UI remain separate', flush=True)

    if args.work:
        run(args.work.resolve())
    else:
        with tempfile.TemporaryDirectory(prefix='nice-friend-direct-media-') as temporary:
            run(Path(temporary))


if __name__ == '__main__':
    main()
