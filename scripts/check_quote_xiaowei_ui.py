"""Real Activity/loader checks with explicit Android/Compose doubles; no device/render claim."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/nice/mm'
UI = APP / 'ui/xiaowei'

# The catalog drives search and enabled entries, but the actual cards and BackHandler are separate.
screens = ' '.join((APP / 'ui/FeatureScreens.kt').read_text().split()).replace('com.nice.mm.core.feature.', '')
assert 'if (route == QuoteXiaoweiSettings.ROUTE) { QuoteXiaoweiPage(model) return }' in screens
cards = screens.split('val category = Categories.entries', 1)[1]
advanced = cards.split('category == Categories.ADVANCED)', 1)[1].split('else if (category ==', 1)[0]
assert cards.count('QuoteXiaoweiSettings.ROUTE') == 1, 'Expected exactly one quote card across categories'
assert any('onClick = { navigate(QuoteXiaoweiSettings.ROUTE) }' in card and 'Text(QuoteXiaoweiSettings.TITLE,' in card
           for card in advanced.split('FeatureNavigationCard(')[1:]), 'Expected the named quote card in 黑科技'
back = (APP / 'ui/NiceApp.kt').read_text().split('featureRoute = when {', 1)[1].split('else ->', 1)[0]
assert back.count('QuoteXiaoweiSettings.ROUTE') == 1
target = back.split('QuoteXiaoweiSettings.ROUTE', 1)[1].partition('->')[2].split()
assert target and target[0] == 'Categories.ADVANCED.route', 'Quote settings must return to 黑科技'
print('PASS source navigation: one 黑科技 card, quote settings page and return to 黑科技', flush=True)

activity = (APP / 'QuoteXiaoweiActivity.kt').read_text()
comparison = (UI / 'QuoteImageComparison.kt').read_text()
loader = (UI / 'QuoteImageLoader.kt').read_text()
assert activity.count('remote?.send(P.SEND,') == 1
assert 'view.canSend' in activity and 'sendAttempted = true' in activity
assert 'finally { closeDescriptor(original); closeDescriptor(result) }' in activity
assert 'nextRevision < revision' in activity and 'data.getString(P.OPERATION) != operation' in activity
assert 'putParcelable(P.REPLY, reply)' in activity and 'HostSession(this)' in activity
assert all(x not in activity + comparison + loader for x in ('rememberSaveable', 'Log.', 'ConfigStore', 'FileOutputStream', 'decodeByteArray', 'ByteArrayOutputStream', 'WebView', 'CapsuleChoice'))
assert 'clipRect(right = x) { fitted(before) }' in comparison and 'fitted(after)' in comparison
assert '向左拖看改后，向右拖看改前' in comparison and 'setProgress' in comparison
assert 'NiceDialogSurface(' in comparison and 'Text(state.message,' in comparison
assert 'if (!state.textSource || state.result != null || state.textReply || state.sendAttempted) NiceDialogButton(onClick = onSend, enabled = state.canSend' in comparison
assert 'DisposableEffect(original, result)' in comparison and 'original.retain()' in comparison
assert 'SelectionContainer { Text(state.answer' in comparison and 'state.original != null && state.result != null' in comparison
assert 'inSampleSize = sample' in loader and 'ArrayBlockingQueue(1)' in loader
assert 'MAX_SOURCE_PIXELS' in loader and 'MAX_PREVIEW_PIXELS' in loader and 'allocationByteCount' in loader
print('PASS source boundaries: one explicit SEND, weak host session, stale fd cleanup, Nice work card/divider and bounded worker decode', flush=True)

java = {
'android/annotation/SuppressLint.java': 'package android.annotation; public @interface SuppressLint {String[] value();}',
'android/R.java': 'package android; public final class R {public static final class color {public static final int transparent=0;}}',
'android/os/RemoteException.java': 'package android.os; public class RemoteException extends Exception {}',
'android/os/IBinder.java': '''package android.os; public interface IBinder {interface DeathRecipient {void binderDied();}
void linkToDeath(DeathRecipient d,int f)throws RemoteException;boolean unlinkToDeath(DeathRecipient d,int f);boolean isBinderAlive();}''',
'android/os/Binder.java': '''package android.os;public class Binder implements IBinder {private DeathRecipient death;public boolean alive=true;
public void linkToDeath(DeathRecipient d,int f)throws RemoteException{if(!alive)throw new RemoteException();death=d;}
public boolean unlinkToDeath(DeathRecipient d,int f){death=null;return true;}public boolean isBinderAlive(){return alive;}
public void die(){alive=false;if(death!=null)death.binderDied();}}''',
'android/os/Looper.java': 'package android.os;public class Looper {private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}}',
'android/os/Build.java': '''package android.os;public class Build {
public static class VERSION {public static int SDK_INT=30;}public static class VERSION_CODES {public static final int R=30;}}''',
'android/os/SystemClock.java': 'package android.os;public class SystemClock {public static long uptimeMillis(){return 0;}}',
'android/os/Handler.java': '''package android.os;public class Handler {
private record Task(Handler owner,Runnable action,Object token){} public static boolean rejecting;public static Runnable afterPost;
private static final java.util.concurrent.LinkedBlockingQueue<Task> queue=new java.util.concurrent.LinkedBlockingQueue<>();
private static final java.util.List<Task> delayed=new java.util.ArrayList<>();public Handler(Looper l){}
public boolean post(Runnable r){return postAtTime(r,null,0);}public boolean postAtTime(Runnable r,Object token,long time){if(rejecting)return false;queue.add(new Task(this,r,token));Runnable hook=afterPost;if(hook!=null){afterPost=null;hook.run();}return true;}
public boolean postDelayed(Runnable r,long time){synchronized(delayed){delayed.add(new Task(this,r,null));}return true;}
public void removeCallbacks(Runnable r){queue.removeIf(t->t.owner()==this&&t.action()==r);synchronized(delayed){delayed.removeIf(t->t.owner()==this&&t.action()==r);}}
public void removeCallbacksAndMessages(Object token){queue.removeIf(t->t.owner()==this&&(token==null||token==t.token()));synchronized(delayed){delayed.removeIf(t->t.owner()==this&&(token==null||token==t.token()));}}
public static void runOne()throws Exception{Task task=queue.poll(3,java.util.concurrent.TimeUnit.SECONDS);if(task==null)throw new AssertionError("main delivery timeout");task.action().run();}
public static void drain(){Task t;while((t=queue.poll())!=null)t.action().run();}
public static void expire(){java.util.List<Task> copy;synchronized(delayed){copy=new java.util.ArrayList<>(delayed);delayed.clear();}for(Task t:copy)t.action().run();}
}''',
'android/os/Bundle.java': '''package android.os;public class Bundle {private final java.util.Map<String,Object> v=new java.util.HashMap<>();
public void putBinder(String k,IBinder x){v.put(k,x);}public IBinder getBinder(String k){return (IBinder)v.get(k);}
public void putInt(String k,int x){v.put(k,x);}public int getInt(String k,int d){Object x=v.get(k);return x instanceof Integer?(Integer)x:d;}
public void putLong(String k,long x){v.put(k,x);}public long getLong(String k,long d){Object x=v.get(k);return x instanceof Long?(Long)x:d;}
public void putString(String k,String x){v.put(k,x);}public String getString(String k){return (String)v.get(k);}
public void putParcelable(String k,Object x){v.put(k,x);}@SuppressWarnings("unchecked")public <T>T getParcelable(String k){return (T)v.get(k);}}''',
'android/os/ResultReceiver.java': 'package android.os;public class ResultReceiver {public ResultReceiver(Handler h){}protected void onReceiveResult(int c,Bundle b){}public void send(int c,Bundle b){onReceiveResult(c,b);}}',
'android/content/Intent.java': '''package android.content;public class Intent {private final android.os.Bundle e=new android.os.Bundle();public android.os.Bundle getExtras(){return e;}
public Intent putExtra(String k,int v){e.putInt(k,v);return this;}public Intent putExtra(String k,String v){e.putString(k,v);return this;}
public Intent putExtra(String k,Object v){e.putParcelable(k,v);return this;}public int getIntExtra(String k,int d){return e.getInt(k,d);}
public String getStringExtra(String k){return e.getString(k);}public <T>T getParcelableExtra(String k){return e.getParcelable(k);}}''',
'android/view/Window.java': 'package android.view;public class Window {public void setBackgroundDrawableResource(int x){}}',
'android/view/MotionEvent.java': 'package android.view;public class MotionEvent {}',
'android/view/KeyEvent.java': 'package android.view;public class KeyEvent {}',
'android/app/Activity.java': '''package android.app;public class Activity {private android.content.Intent intent=new android.content.Intent();private android.view.Window window=new android.view.Window();
public boolean finishing,destroyed;public Runnable dispose=()->{};public android.content.Intent getIntent(){return intent;}public void setIntent(android.content.Intent i){intent=i;}
public android.view.Window getWindow(){return window;}public boolean isTaskRoot(){return false;}public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}
 public void finish(){finishing=true;}public void finishAndRemoveTask(){finish();}public void onCreate(android.os.Bundle b){}public void onResume(){}public void onStop(){}
public void onDestroy(){destroyed=true;dispose.run();}public boolean dispatchTouchEvent(android.view.MotionEvent e){return false;}public boolean dispatchKeyEvent(android.view.KeyEvent e){return false;}}''',
'androidx/activity/ComponentActivity.java': 'package androidx.activity;public class ComponentActivity extends android.app.Activity {}',
'android/graphics/Bitmap.java': '''package android.graphics;public class Bitmap {public enum Config {ARGB_8888}private final int w,h;private boolean recycled;
public static final java.util.List<Bitmap> made=new java.util.concurrent.CopyOnWriteArrayList<>();public Bitmap(int w,int h){this.w=w;this.h=h;made.add(this);}
public int getWidth(){return w;}public int getHeight(){return h;}public int getAllocationByteCount(){return w*h*4;}public boolean isRecycled(){return recycled;}public void recycle(){if(recycled)throw new AssertionError("double recycle");recycled=true;}}''',
'android/os/ParcelFileDescriptor.java': '''package android.os;public class ParcelFileDescriptor implements AutoCloseable {
private static final java.util.Map<java.io.FileDescriptor,ParcelFileDescriptor> all=new java.util.concurrent.ConcurrentHashMap<>();
private final java.io.FileDescriptor fd=new java.io.FileDescriptor();public final int width,height;public final long bytes;public boolean closed,readonly=true,seekable=true;
public java.util.concurrent.CountDownLatch entered,unblock;public ParcelFileDescriptor(int w,int h,long b){width=w;height=h;bytes=b;all.put(fd,this);}
public int getFd(){return 42;}
public java.io.FileDescriptor getFileDescriptor(){return fd;}public long getStatSize(){return bytes;}public void close(){closed=true;}public static ParcelFileDescriptor of(java.io.FileDescriptor fd){return all.get(fd);}}''',
'android/graphics/BitmapFactory.java': '''package android.graphics;public class BitmapFactory {public static int lastSample;public static boolean oversize,returnNull;
public static class Options {public boolean inJustDecodeBounds,inScaled;public int outWidth,outHeight,inSampleSize=1;public Bitmap.Config inPreferredConfig;}
public static Bitmap decodeFileDescriptor(java.io.FileDescriptor fd,Object rect,Options o){android.os.ParcelFileDescriptor p=android.os.ParcelFileDescriptor.of(fd);
if(p.closed)throw new AssertionError("closed fd used");if(o.inJustDecodeBounds){o.outWidth=p.width;o.outHeight=p.height;return null;}
if(p.entered!=null){p.entered.countDown();try{if(!p.unblock.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("decode timeout");}catch(InterruptedException e){throw new AssertionError(e);}}
lastSample=o.inSampleSize;if(returnNull)return null;return new Bitmap(oversize?p.width:(p.width+o.inSampleSize-1)/o.inSampleSize,oversize?p.height:(p.height+o.inSampleSize-1)/o.inSampleSize);}}''',
'android/system/OsConstants.java': '''package android.system;public class OsConstants {
public static final int F_GETFL=3,O_ACCMODE=3,O_RDONLY=0,SEEK_SET=0,S_IFLNK=0120000,S_IRUSR=0400,S_IWUSR=0200,S_IXUSR=0100;
public static boolean S_ISLNK(int mode){return (mode & 0170000)==S_IFLNK;}}''',
'android/system/StructStat.java': 'package android.system;public class StructStat {public final int st_mode;public StructStat(int mode){st_mode=mode;}}',
'android/system/Os.java': '''package android.system;public class Os {
public static int linkMode;
public static StructStat lstat(String path){
 if(android.os.Build.VERSION.SDK_INT>=30||!path.equals("/proc/self/fd/42"))throw new AssertionError("unexpected fd lookup");
 if(linkMode<0)throw new SecurityException();return new StructStat(linkMode);}
public static int fcntlInt(java.io.FileDescriptor fd,int cmd,int arg){
 if(android.os.Build.VERSION.SDK_INT<30)throw new NoSuchMethodError("fcntlInt");
 return android.os.ParcelFileDescriptor.of(fd).readonly?0:2;}
public static long lseek(java.io.FileDescriptor fd,long pos,int whence){if(!android.os.ParcelFileDescriptor.of(fd).seekable)throw new IllegalArgumentException();return pos;}}''',
'com/nice/mm/runtime/config/ReceiverTransport.java': 'package com.nice.mm.runtime.config;public class ReceiverTransport {public static android.os.ResultReceiver remote(android.os.ResultReceiver r){return r;}}',
'com/nice/mm/runtime/host/monet/MonetUiTheme.java': 'package com.nice.mm.runtime.host.monet;public class MonetUiTheme {public static class Snapshot {}public static Snapshot fromIntent(android.content.Intent i){return null;}}',
}

kotlin = {
'Compose.kt': '''package androidx.compose.runtime
import kotlin.reflect.KProperty
class MutableState<T>(var value:T)
fun <T> mutableStateOf(value:T)=MutableState(value)
operator fun <T> MutableState<T>.getValue(owner:Any?,property:KProperty<*>):T=value
operator fun <T> MutableState<T>.setValue(owner:Any?,property:KProperty<*>,v:T){value=v}
''',
'Edge.kt': 'package androidx.activity\nfun ComponentActivity.enableEdgeToEdge(){}\n',
'ActivityCompose.kt': '''package androidx.activity.compose
fun androidx.activity.ComponentActivity.setContent(content:()->Unit){com.nice.mm.ui.xiaowei.Render.render=content;dispose=Runnable{com.nice.mm.ui.xiaowei.Render.dispose()};content()}
fun BackHandler(onBack:()->Unit){com.nice.mm.ui.xiaowei.Render.back=onBack}
''',
'Theme.kt': 'package com.nice.mm.ui.theme\nfun NiceTheme(snapshot:com.nice.mm.runtime.host.monet.MonetUiTheme.Snapshot?,content:()->Unit){content()}\n',
'Window.kt': '''package com.nice.mm.ui.xiaowei
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol as P
''' + comparison[comparison.index('internal data class QuoteXiaoweiUiState('):comparison.index('/** A Nice image work window')] + '''
internal object Render {
  var state=QuoteXiaoweiUiState();var render:()->Unit={};var send:()->Unit={};var inspect:()->Unit={};var back:()->Unit={};var dismiss:()->Unit={};var draw:()->Unit={}
 var original:QuotePreview?=null;var result:QuotePreview?=null
 fun dispose(){original?.close();result?.close();original=null;result=null}
}
internal fun QuoteXiaoweiWindow(state:QuoteXiaoweiUiState,onSend:()->Unit,onClose:()->Unit,onDrawn:()->Unit,onCheckImage:()->Unit){
 if(Render.original!==state.original){state.original?.retain();Render.original?.close();Render.original=state.original}
 if(Render.result!==state.result){state.result?.retain();Render.result?.close();Render.result=state.result}
  Render.state=state;Render.send=onSend;Render.dismiss=onClose;Render.draw=onDrawn;Render.inspect=onCheckImage
}
''',
}

kotlin['Checks.kt'] = '''package com.nice.mm.ui.xiaowei
import android.content.Intent
import android.graphics.*
import android.os.*
import android.system.Os
import android.system.OsConstants.*
import com.nice.mm.HostSession
import com.nice.mm.QuoteXiaoweiActivity
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol as P
import java.util.concurrent.*

internal object QuoteUiChecks {
 fun workers():ThreadPoolExecutor = QuoteImageLoader::class.java.getDeclaredField("workers").apply{isAccessible=true}.get(null) as ThreadPoolExecutor
 fun workerExit(){val done=CountDownLatch(1);check(workers().queue.offer(Runnable{done.countDown()},3,TimeUnit.SECONDS));check(done.await(3,TimeUnit.SECONDS))}
 fun image(w:Int=4000,h:Int=3000,bytes:Long=1024)=ParcelFileDescriptor(w,h,bytes)
 fun freeOwner(){val l=QuoteImageLoader.open();check(l!=null){"owner leaked"};l.close()}
 class Host:ResultReceiver(null){val commands=mutableListOf<Int>();var reply:ResultReceiver?=null;var rev=0
  override fun onReceiveResult(c:Int,b:Bundle?){commands+=c;if(c==P.CONNECT){check(b!!.getInt(P.VERSION_KEY,-1)==P.VERSION&&b.getString(P.OPERATION)=="one");reply=b.getParcelable(P.REPLY)}}
  fun state(status:Int,original:ParcelFileDescriptor?=null,result:ParcelFileDescriptor?=null,revision:Int=++rev,op:String="one",message:String?=null,question:String?=null,answer:String?=null,ended:Boolean=false,offer:Boolean=false){
   reply!!.send(P.STATE,Bundle().apply{putString(P.OPERATION,op);putInt(P.VERSION_KEY,P.VERSION);putInt(P.REVISION,revision);putInt(P.STATUS,status);putString(P.PROMPT,"修改背景")
    if(ended)putInt(P.ANSWER_COMPLETE,1)
    if(offer)putInt(P.TEXT_REPLY,1)
    if(message!=null)putString(P.MESSAGE,message)
    if(question!=null){putInt(P.TEXT_SOURCE,1);putString(P.QUESTION,question)}
    if(answer!=null)putString(P.ANSWER,answer)
    if(original!=null){putParcelable(P.ORIGINAL,original);putLong(P.ORIGINAL_BYTES,original.statSize)}
    if(result!=null){putParcelable(P.RESULT,result);putLong(P.RESULT_BYTES,result.statSize)}})
  }
 }
 fun launch(binder:Binder=Binder()):Pair<QuoteXiaoweiActivity,Host>{val host=Host();val page=QuoteXiaoweiActivity()
  page.intent=Intent().putExtra(P.EXTRA,host).putExtra(P.VERSION_KEY,P.VERSION).putExtra(P.OPERATION,"one").also{it.extras.putBinder(HostSession.EXTRA,binder)}
  page.onCreate(null);Render.render();return page to host
 }
 @JvmStatic fun main(args:Array<String>){
  var preview:QuotePreview?=null
  var l=QuoteImageLoader.open()!!;val source=image();check(l.load(source,source.statSize){preview=it});Handler.runOne();workerExit()
  check(source.closed&&BitmapFactory.lastSample==4&&preview!!.bitmap.width*preview!!.bitmap.height<=2_000_000)
  preview!!.retain();l.close();check(QuoteImageLoader.open()==null);preview!!.close();check(!preview!!.bitmap.isRecycled)
  preview!!.close();check(preview!!.bitmap.isRecycled);freeOwner()
  for(kind in 0..5){l=QuoteImageLoader.open()!!;val invalid=when(kind){0->image(bytes=16L*1024*1024+1);1->image(16385,1);2->image(8000,8000);else->image()}
   if(kind==3)invalid.readonly=false;if(kind==4)invalid.seekable=false
   var received=false
   if(kind==0){check(!l.load(invalid,invalid.statSize){error("refusal callback")})}
   else {if(kind==5)BitmapFactory.oversize=true;check(l.load(invalid,invalid.statSize){check(it==null);received=true});Handler.runOne();workerExit();check(received);BitmapFactory.oversize=false}
   check(invalid.closed);l.close();freeOwner()
  }
  println("PASS readonly fds/encoded byte/source edge+pixel/preview allocation limits, sampling and two-owner reference recycling")
  val readLink=S_IFLNK or S_IRUSR or S_IXUSR
  for(api in 27..29){
   Build.VERSION.SDK_INT=api
   for(mode in listOf(readLink,readLink or S_IWUSR,S_IFLNK or S_IWUSR,S_IFLNK,S_IRUSR,-1)){
    Os.linkMode=mode
    l=QuoteImageLoader.open()!!;val fd=image()
    check(l.load(fd,fd.statSize){check((it!=null)==(mode==readLink));it?.close()})
    Handler.runOne();workerExit();check(fd.closed);l.close();freeOwner()
   }
  }
  Build.VERSION.SDK_INT=30
  println("PASS API 27-29 accept only read-only fd links, reject missing permissions and denied lookups, release ownership")
  l=QuoteImageLoader.open()!!;val running=image();running.entered=CountDownLatch(1);running.unblock=CountDownLatch(1)
  check(l.load(running,running.statSize){error("late callback")});check(running.entered.await(3,TimeUnit.SECONDS))
  val queued=image();check(l.load(queued,queued.statSize){error("queued callback")});val refused=image();check(!l.load(refused,refused.statSize){})
  l.close();check(queued.closed&&refused.closed&&!running.closed&&QuoteImageLoader.open()==null)
  running.unblock.countDown();workerExit();Handler.drain();check(running.closed);freeOwner()
   println("PASS running cancellation waits actual native exit, queued/refused fds close and old owner blocks reopen")
   val (early,earlyHost)=launch();early.onStop()
   check(earlyHost.commands.count{it==P.PRESENTATION}==1 && P.CLOSE !in earlyHost.commands)
   earlyHost.state(P.CLOSED);check(early.isFinishing);early.onDestroy();Handler.drain();freeOwner()
   val (drawing,drawHost)=launch();drawing.onResume();check(P.PRESENTATION !in drawHost.commands)
   Render.draw();Render.draw();check(P.PRESENTATION !in drawHost.commands);Handler.drain()
   check(drawHost.commands.count{it==P.PRESENTATION}==1);Render.draw();Handler.drain()
   check(drawHost.commands.count{it==P.PRESENTATION}==1);drawing.onStop()
   check(drawHost.commands.count{it==P.PRESENTATION}==2);drawing.onResume();Handler.drain()
   check(drawHost.commands.count{it==P.PRESENTATION}==3);drawing.finish();drawing.onDestroy();Handler.drain();freeOwner()
   println("PASS presentation waits real draw callback and resumed window; repeats are coalesced and stop hides")
  val (pict,pictHost)=launch();pict.onResume();Render.draw();Handler.drain()
  pictHost.state(P.PROCESSING,answer="改好了");Render.render();Render.draw();Render.draw();Handler.drain()
  Render.draw();Handler.drain();check(pictHost.commands.count{it==P.ANSWER_DRAWN}==1 && !Render.state.canSend)
  pictHost.state(P.PROCESSING,answer="new");Render.render();Render.draw()
  pictHost.state(P.PROCESSING,answer="newest");Render.render();Render.draw();Handler.drain()
  check(pictHost.commands.count{it==P.ANSWER_DRAWN}==2)
  Render.inspect();check(pictHost.commands.count{it==P.CHECK_IMAGE}==1 && P.SEND !in pictHost.commands)
  pict.finish();pict.onDestroy();Handler.drain();freeOwner()
  for (text in listOf(false,true)) {
   val (panel,h)=launch();val q=if(text) "original" else null
   h.state(P.PROCESSING,question=q,answer="one",ended=text,offer=true);Render.render();check(Render.state.canSend)
   val old=Render.send
   h.state(P.PROCESSING,question=q,answer="two",ended=text,offer=true);Render.render();old();check(P.SEND !in h.commands)
   Render.send();Render.send();Render.render();check(!Render.state.canSend&&h.commands.count{it==P.SEND}==1)
   h.state(P.SENDING);h.state(P.SENT);check(panel.isFinishing);panel.onDestroy();Handler.drain();freeOwner()
  }
  val (delayed,dh)=launch()
  dh.state(P.READY,result=image(),revision=4);Handler.runOne();workerExit();Render.render();check(!Render.state.canSend)
  dh.state(P.PROCESSING,original=image(),revision=2,answer="old");Handler.runOne();workerExit();Render.render()
  check(Render.state.answer.isEmpty() && Render.state.status==P.READY && Render.state.canSend)
  delayed.finish();delayed.onDestroy();Handler.drain();freeOwner()
  for (kind in listOf("image","text","stream","sending")) {
   val (turn,ownerHost)=launch();turn.onResume();Render.draw();Handler.drain()
   if (kind=="image" || kind=="sending") {
    ownerHost.state(P.READY,question="quote",result=image());Handler.runOne();workerExit()
   } else ownerHost.state(P.PROCESSING,question="quote",answer="answer",ended=kind=="text")
   Render.render();Render.draw();Handler.drain()
   if (kind=="sending") Render.send()
   turn.onStop()
   check(turn.isFinishing==(kind=="image"||kind=="text"))
   check(ownerHost.commands.count{it==P.SEND}==if(kind=="sending")1 else 0)
   turn.onDestroy();Handler.drain();check(ownerHost.commands.count{it==P.CLOSE}==1);freeOwner()
  }
  println("PASS completed results close on stop, stream and send stay active")
  for(nullResult in listOf(false,true)){
   l=QuoteImageLoader.open()!!;val owner=l;val fd=image();BitmapFactory.returnNull=nullResult
   Handler.afterPost=Runnable {
    if(nullResult) Handler.drain() // Delivery may beat the worker's exit tail, even for no bitmap.
    owner.close();check(QuoteImageLoader.open()==null){"worker exited too early"}
   }
   check(owner.load(fd,fd.statSize){check(it==null&&nullResult)})
   workerExit();Handler.drain();BitmapFactory.returnNull=false;check(fd.closed);freeOwner()
  }
  check(Bitmap.made.all{it.isRecycled})
  println("PASS deterministic published-before-worker-exit close reclaims bitmap; null delivery keeps running ownership")
  val (page,host)=launch();check(host.commands==listOf(P.CONNECT));Render.send();check(P.SEND !in host.commands)
  val original=image();host.state(P.PROCESSING,original=original);Handler.runOne();workerExit();Render.render()
  check(Render.state.original!=null&&!Render.state.canSend);val stale=image();host.state(P.READY,result=stale,revision=0);check(stale.closed)
  val foreign=image();host.state(P.READY,result=foreign,op="other");check(foreign.closed)
  host.state(P.PROCESSING,answer="early text");Render.render();check(!Render.state.canSend)
  val result=image();host.state(P.READY,result=result,answer="");Render.render()
  check(!Render.state.canSend&&Render.state.answer.isEmpty())
  Handler.runOne();workerExit();Render.render();check(Render.state.canSend&&host.commands==listOf(P.CONNECT))
  val before=Render.state.original!!.bitmap;val after=Render.state.result!!.bitmap
  Render.send();Render.send();Render.render();check(host.commands.count{it==P.SEND}==1&&!Render.state.canSend)
  Handler.expire();Render.render();check(host.commands.count{it==P.SEND}==1&&Render.state.message.contains("不会重复发送"))
  host.state(P.SENDING);host.state(P.SENT);check(page.isFinishing&&host.commands.count{it==P.CLOSE}==1)
  page.onDestroy();Handler.drain();check(before.isRecycled&&after.isRecycled);freeOwner()
  val late=image();host.state(P.READY,result=late);check(late.closed)
  println("PASS production Activity connects, streams real previews, rejects stale/foreign fds, requires one explicit SEND and does not retry uncertain send")
  check(P.VERSION==2)
  val previousDecoder=QuoteImageLoader.open()!!
  val (reader,rh)=launch()
  val obsolete=image()
  rh.reply!!.send(P.STATE,Bundle().apply{putString(P.OPERATION,"one");putInt(P.VERSION_KEY,1);putInt(P.REVISION,55)
   putInt(P.STATUS,P.READY);putParcelable(P.RESULT,obsolete)})
  check(obsolete.closed)
  rh.state(P.PROCESSING,revision=1,question="hello",answer="你")
  Render.render();check(Render.state.textSource&&Render.state.question=="hello"&&Render.state.answer=="你")
  rh.state(P.PROCESSING,revision=1,question="hello",answer="你好")
  Render.render();Render.send();check(!Render.state.canSend&&Render.state.answer=="你好"&&P.SEND !in rh.commands)
  Handler.expire();Render.render();check(Render.state.answer=="你好"&&rh.commands.count{it==P.CLOSE}==1)
  Render.dismiss();reader.onDestroy();Handler.drain();previousDecoder.close();freeOwner()
  val (generated,gh)=launch()
  gh.state(P.PROCESSING,question="quote",answer="caption")
  val unexpected=image();val generatedImage=image()
  gh.state(P.READY,original=unexpected,result=generatedImage);Handler.runOne();workerExit();Render.render()
  check(unexpected.closed&&Render.state.original==null&&Render.state.result!=null&&Render.state.canSend)
  check(P.SEND !in gh.commands);Render.send();Render.send();check(gh.commands.count{it==P.SEND}==1)
  Render.dismiss();generated.onDestroy();Handler.drain();freeOwner()
  println("PASS quoted text, same-revision stream refresh, retained answer on timeout, no image SEND")
  val (processing,processingHost)=launch();val waiting=image()
  processingHost.state(P.PROCESSING,original=waiting,revision=1,message="请求已提交，等待问小薇回执…")
  Handler.runOne();workerExit();Render.render()
  check(Render.state.status==P.PROCESSING&&Render.state.message.contains("等待问小薇回执"))
  processingHost.state(P.PROCESSING,revision=1,message="已收到问小薇回执，正在接收回答…")
  Render.render()
  check(Render.state.message.contains("正在接收回答"))
  Handler.expire();Render.render()
  check(Render.state.status==P.FAILED&&Render.state.message.contains("超过 5 分钟")&&P.SEND !in processingHost.commands
    && processingHost.commands.count{it==P.CLOSE}==1)
  Render.dismiss();processing.onDestroy();Handler.drain();freeOwner()
  println("PASS same-revision stage updates preserve one bounded processing deadline and timeout closes without sending")
  for(turn in 0 until 20){val action=turn%4;val binder=Binder();val (p,h)=launch(binder)
   when(action){0->Render.dismiss();1->Render.back();2->{binder.die();Handler.drain()};else->h.state(P.CLOSED)}
   check(p.isFinishing&&P.SEND !in h.commands);p.onDestroy();check(h.commands.count{it==P.CLOSE}==if(action==3)0 else 1);freeOwner()
  }
  val (failed,fh)=launch();val hint="微信图片格式转换失败，请在微信中查看原图后重新引用"
  fh.state(P.FAILED,message=hint);Handler.expire();Render.render()
  check(Render.state.status==P.FAILED&&Render.state.message==hint&&!Render.state.canSend)
  Render.send();Render.dismiss();check(failed.isFinishing);failed.onDestroy();freeOwner()
  check(fh.commands==listOf(P.CONNECT,P.CLOSE))
  println("PASS host FAILED hint retained, send disabled and one CLOSE")
  val (broken,bh)=launch();bh.state(P.READY);Handler.expire();Render.render();check(Render.state.status==P.FAILED&&!Render.state.canSend&&P.SEND !in bh.commands)
  val bad=image();bh.state(P.READY,result=bad);check(bad.closed);broken.finish();broken.onDestroy();freeOwner()
  val (supplemented,sh)=launch();sh.state(P.READY,revision=1);Render.render();check(!Render.state.canSend)
  val first=image();sh.state(P.READY,original=first,revision=1);Handler.runOne();workerExit()
  val second=image();sh.state(P.READY,result=second,revision=1);Handler.runOne();workerExit();Render.render()
  check(Render.state.canSend);val duplicate=image();sh.state(P.READY,result=duplicate,revision=1);check(duplicate.closed)
  Render.dismiss();Render.send();check(supplemented.isFinishing);supplemented.onDestroy();freeOwner();check(P.SEND !in sh.commands)
  check(Bitmap.made.all{it.isRecycled})
  println("PASS 20 blank/back/host death/remote CLOSE cycles, incomplete READY timeout, same-revision fd supplements and duplicate cleanup; no auto send")
  workers().shutdownNow()
 }
}
'''

temporary_root = Path('/tmp/nice-xiaowei-ui-dev')
temporary_root.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory(prefix='checks-', dir=temporary_root) as temp:
    work = Path(temp)
    sources = []
    for name, text in java.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    output = work / 'classes'
    output.mkdir()
    sources += [APP / 'HostSession.java', ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/QuoteXiaoweiProtocol.java']
    subprocess.run(['javac', '--release', '17', '-d', str(output), *map(str, sources)], check=True)
    sources = []
    for name, text in kotlin.items():
        path = work / name
        path.write_text(text)
        sources.append(path)
    sources += [UI / 'QuoteImageLoader.kt', APP / 'QuoteXiaoweiActivity.kt']
    libs = Path('/tmp/pl-kotlin-libs')
    cp = ':'.join(map(str, [output, libs / 'kotlin-stdlib-2.4.0.jar']))
    subprocess.run(['java', '-Xmx384m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                    '-classpath', cp, '-d', str(output), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.ui.xiaowei.QuoteUiChecks'], check=True)
print('PASS quote image Activity/loader checks; Android/R8/ART/Compose drawing/real Binder and codecs remain device acceptance')
