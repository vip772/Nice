"""Execute production root orchestration with explicit component/Android doubles.
Checks aggregate install/close concurrency and rollback, not host business acceptance.
"""
from pathlib import Path
import subprocess, tempfile, argparse
root=Path(__file__).resolve().parents[1]
core='com.nice.mm.runtime.features.redpacket.core'
payment='com.nice.mm.runtime.host.payment'
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--kotlin-libs',type=Path,default=Path('/tmp/pl-kotlin-libs'))
args=parser.parse_args()
stdlib=args.kotlin_libs/'kotlin-stdlib-2.4.0.jar'
compiler=':'.join(map(str,args.kotlin_libs.glob('*.jar')))
fixtures={}
def java(package,name,body):
 fixtures[package.replace('.','/')+'/'+name+'.java']='package '+package+';public class '+name+' {'+body+'}'
java('android.content','Context','public String getPackageName(){return "host";}public void startActivity(Intent i){}')
java('android.content','Intent','public static final int FLAG_ACTIVITY_NEW_TASK=1;public Intent putExtra(String k,String v){return this;}public void setClassName(String p,String c){}public void addFlags(int i){}')
java('android.text','TextUtils','public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}')
java('com.nice.mm.core.feature','FeatureContext','public volatile boolean active=true;public int aborts;public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();public boolean isActive(){return active;}public synchronized void own(AutoCloseable h){owned.add(h);}public int recoveryRequests;public void requestReinstallation(){if(active){recoveryRequests++;abortInstallation();}}public void abortInstallation(){active=false;aborts++;for(var h:java.util.List.copyOf(owned))try{h.close();}catch(Exception ignored){}}public void submit(Runnable r){if(active)r.run();}')
java(payment,'Probe','public static boolean failConstructor,failInstall,failClose;public static int installs,closes,receives;public static java.util.concurrent.CountDownLatch entered,release;public static void install(){installs++;if(failInstall)throw new IllegalStateException();if(entered!=null){entered.countDown();try{if(!release.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError();}catch(InterruptedException e){throw new AssertionError(e);}}}public static void reset(){failConstructor=false;failInstall=false;failClose=false;installs=closes=receives=0;entered=null;release=null;}')
java(payment,'PaymentMediaFiles','public PaymentMediaFiles(com.nice.mm.core.feature.FeatureContext c,android.content.Context a){}')
java(payment,'PaymentDirectory','public PaymentDirectory(com.nice.mm.core.feature.FeatureContext c){if(Probe.failConstructor)throw new IllegalStateException();}public String account(){return "self";}public void verifyAccount(){}public void close(){Probe.closes++;}')
java(payment,'PaymentResources','final com.nice.mm.core.feature.FeatureContext c;boolean closed;public PaymentResources(com.nice.mm.core.feature.FeatureContext c,Object h){this.c=c;}public boolean isClosed(){return closed||!c.isActive();}public void reportStage(){}public void report(Throwable t){}public boolean post(String k,long d,Runnable r){if(isClosed())return false;r.run();return true;}public void close(){closed=true;if(Probe.failClose)throw new AssertionError();}')
java(payment,'PaymentMessagePayload','public PaymentMessagePayload(long v,ClassLoader l){}')
java(payment,'PaymentSceneTypes','public PaymentSceneTypes(long v,ClassLoader l){}')
for sender in ('PaymentTextSender','PaymentXmlSender','PaymentFileSender','PaymentEmojiSender'):
 java(payment,sender,'public '+sender+'(com.nice.mm.core.feature.FeatureContext c,long v,ClassLoader l){}')
java(payment,'PaymentFavoriteSender','public PaymentFavoriteSender(com.nice.mm.core.feature.FeatureContext c,android.content.Context h,long v,ClassLoader l,PaymentDirectory d){}')
for sender in ('PaymentImageSender','PaymentVideoSender','PaymentVoiceSender'):
 java(payment,sender,'public '+sender+'(com.nice.mm.core.feature.FeatureContext c,android.content.Context h,long v,ClassLoader l){}')
java(payment,'PaymentNetwork','public PaymentNetwork(com.nice.mm.core.feature.FeatureContext c,long v,ClassLoader l){}')
java(payment,'PaymentReflection','public static Class<?> loadClass(String n,ClassLoader l)throws Exception{throw new ClassNotFoundException();}public static Object invokeStaticMethod(Class<?> c,String m,Object... a){return null;}')
java(core,'RedPacketSettings','public RedPacketSettings(com.nice.mm.core.feature.FeatureContext c,com.nice.mm.core.feature.PaymentConfiguration p){}public static final String KEY_LOG_ENABLE="log",KEY_SKIP_SELF="self",KEY_MODE="mode",KEY_KW_MODE="kw",KEY_KEYWORDS="keywords",KEY_DELAY_VALUE="delay",KEY_DELAY_UNIT="unit";public boolean isEnabled(){return true;}public boolean shouldSkipPrivateChat(String t){return false;}public boolean getBoolean(String k,boolean d){return d;}public int getInt(String k,int d){return d;}public String getString(String k,String d){return d;}public Hooks getPaymentHooks(){return new Hooks();}public static class Hooks{public void requireHealthy(){}}')
java(core,'RedPacketEffectiveRule','public long retainedBytes(){return 512;}public long nextDelayMillis(){return 0;}public int getGrabMode(){return 1;}public String getSourceName(){return "fixture";}')
java(core,'RedPacketRuleResolver','public RedPacketRuleResolver(RedPacketSettings s){}public RedPacketEffectiveRule resolve(String t,String s){return new RedPacketEffectiveRule();}public static RedPacketEffectiveRule legacyRule(RedPacketSettings s){return new RedPacketEffectiveRule();}')
java(core,'RedPacketStats','public RedPacketStats(com.nice.mm.core.feature.FeatureContext c,com.nice.mm.core.feature.PaymentConfiguration p,RedPacketState s){}public boolean incrementSuccess(String u){return true;}')
java(core,'RedPacketNewGroupBlocker','public RedPacketNewGroupBlocker(RedPacketSettings s,com.nice.mm.runtime.features.redpacket.detect.RedPacketDatabaseHook d,java.util.function.Consumer<String> l){}public AutoCloseable install(){return this::destroy;}public void destroy(){com.nice.mm.runtime.host.payment.Probe.closes++;}')
detect='com.nice.mm.runtime.features.redpacket.detect'
callback='public interface Callback{void accept(String source,String xml,String sender,String talker,String url,String exclusive);}'
for name,argument in [('RedPacketDatabaseHook','ClassLoader'),('RedPacketMessageHook',payment+'.PaymentMessagePayload')]:
 java(detect,name,callback+'public final Callback callback;public '+name+'(com.nice.mm.core.feature.FeatureContext c,'+argument+' a,'+core+'.RedPacketSettings s,java.util.function.Supplier<String> login,Callback callback,java.util.function.Consumer<String> log){this.callback=callback;}public void directory('+payment+'.PaymentDirectory d){}public void install(){'+payment+'.Probe.install();}public void destroy(){'+payment+'.Probe.closes++;}')
java(detect,'RedPacketFilter','public RedPacketFilter('+core+'.RedPacketSettings s){}public String getRejectReason(String s,String t,String c,String e,String m,'+core+'.RedPacketEffectiveRule r){return null;}')
notify='com.nice.mm.runtime.features.redpacket.notify'
java(notify,'RedPacketNotifier','public RedPacketNotifier(com.nice.mm.core.feature.FeatureContext c,android.content.Context a){}public void destroy(){'+payment+'.Probe.closes++;}')
java(notify,'RedPacketTemplateFormatter','public RedPacketTemplateFormatter('+core+'.RedPacketState s,'+core+'.RedPacketSettings t,java.util.function.Consumer<String> l,'+payment+'.PaymentDirectory d){}')
java(notify,'RedPacketNotificationCenter','public RedPacketNotificationCenter('+core+'.RedPacketSettings s,'+core+'.RedPacketState state,'+core+'.RedPacketStats stats,RedPacketNotifier n,RedPacketTemplateFormatter f){}public void notifyReceived(String a,String t,String u,'+core+'.RedPacketEffectiveRule r){}public void notifyFailed(String t,String u,String reason,'+core+'.RedPacketEffectiveRule r){}public void notifyIncoming(String t,String u,'+core+'.RedPacketEffectiveRule r){}')
reply='com.nice.mm.runtime.features.redpacket.reply'
java(reply,'RedPacketAutoReply','public RedPacketAutoReply(com.nice.mm.core.feature.FeatureContext c,'+core+'.RedPacketSettings s,'+core+'.RedPacketState state,java.util.function.Supplier<String> login,java.util.function.Consumer<String> log,'+notify+'.RedPacketTemplateFormatter f,'+payment+'.PaymentTextSender text,'+payment+'.PaymentXmlSender xml,'+payment+'.PaymentImageSender image,'+payment+'.PaymentFileSender file,'+payment+'.PaymentFavoriteSender favorite,'+payment+'.PaymentEmojiSender emoji,'+payment+'.PaymentVideoSender video,'+payment+'.PaymentVoiceSender voice){}public void mediaFiles('+payment+'.PaymentMediaFiles files){}public void replyAfterGrabbed(String u,String t,String a,boolean self){}public void destroy(){'+payment+'.Probe.closes++;}')
java(reply,'RedPacketWishSender','public RedPacketWishSender('+payment+'.PaymentSceneTypes t,'+core+'.RedPacketSettings s,'+payment+'.PaymentNetwork n,java.util.function.Consumer<String> log){}public void sendFromOpenResult(String id,Object j){}')
grab='com.nice.mm.runtime.features.redpacket.grab'
java(grab,'RedPacketUiAutomator','public interface Received{void accept(String u,String a,boolean self);}public RedPacketUiAutomator(com.nice.mm.core.feature.FeatureContext c,ClassLoader l,'+core+'.RedPacketSettings s,java.util.function.Predicate<String> filter,Received received,java.util.function.BiConsumer<String,String> failed,java.util.function.Consumer<String> log){}public void grabMode(java.util.function.ToIntFunction<String> resolver){}public void install(){}public void destroy(){'+payment+'.Probe.closes++;}')
java(grab,'RedPacketSilentHandler','public interface Received{void accept(String a,String t,String u,String id,Object j);}public interface Failed{void accept(String t,String u,String id,String reason);}public RedPacketSilentHandler(com.nice.mm.core.feature.FeatureContext c,'+payment+'.PaymentSceneTypes types,'+core+'.RedPacketSettings s,'+core+'.RedPacketState state,'+payment+'.PaymentNetwork n,java.util.function.Predicate<String> stats,Received received,Failed failed){}public void hookReceiveCallback(){}public void hookOpenCallback(){}public void tryReceive(String x,String t,String u){'+payment+'.Probe.receives++;}public void destroy(){'+payment+'.Probe.closes++;}')
fixtures['RootChecks.java']='''import com.nice.mm.runtime.features.redpacket.core.*;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.FeatureContext;
public class RootChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static RedPacketHooker root(FeatureContext c)throws Exception{return new RedPacketHooker(c,new android.content.Context(),RootChecks.class.getClassLoader(),3180,null);}
 public static void main(String[] args)throws Exception{
  Probe.reset();var c=new FeatureContext();var r=root(c);r.hookAll();int installs=Probe.installs;r.hookAll();check(Probe.installs==installs);r.destroy();r.destroy();check(r.isDestroyed());r.hookAll();check(Probe.installs==installs);
  Probe.reset();c=new FeatureContext();r=root(c);Probe.failClose=true;r.destroy();check(r.isDestroyed()&&Probe.closes==8);
  Probe.reset();c=new FeatureContext();r=root(c);r.hookAll();
  var messageField=r.getClass().getDeclaredField("messageHook");messageField.setAccessible(true);
  var databaseField=r.getClass().getDeclaredField("databaseHook");databaseField.setAccessible(true);
  var main=(com.nice.mm.runtime.features.redpacket.detect.RedPacketMessageHook)messageField.get(r);
  var fallback=(com.nice.mm.runtime.features.redpacket.detect.RedPacketDatabaseHook)databaseField.get(r);
  main.callback.accept("main","xml","sender","room@chatroom","wx?sendid=one",null);
  fallback.callback.accept("db","xml","sender","room@chatroom","wx?sendid=one",null);
  main.callback.accept("main","xml","sender","room@chatroom","wx?sendid=one",null);check(Probe.receives==1);
  fallback.callback.accept("db","xml","sender","room@chatroom","wx?sendid=two",null);check(Probe.receives==2);
  r.destroy();main.callback.accept("main","xml","sender","room@chatroom","wx?sendid=late",null);check(Probe.receives==2);c.abortInstallation();
  Probe.reset();Probe.failConstructor=true;c=new FeatureContext();try{root(c);throw new AssertionError();}catch(IllegalStateException expected){check(!c.active&&c.aborts==1);}
  Probe.reset();c=new FeatureContext();r=root(c);Probe.failInstall=true;try{r.hookAll();throw new AssertionError();}catch(IllegalStateException expected){check(!c.active&&r.isDestroyed()&&Probe.closes>=8);}
  Probe.reset();c=new FeatureContext();var concurrent=root(c);Probe.entered=new java.util.concurrent.CountDownLatch(1);Probe.release=new java.util.concurrent.CountDownLatch(1);var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
  Thread installer=new Thread(()->{try{concurrent.hookAll();}catch(Throwable e){failure.set(e);}});installer.start();check(Probe.entered.await(2,java.util.concurrent.TimeUnit.SECONDS));
  try{concurrent.hookAll();throw new AssertionError();}catch(IllegalStateException expected){}
  Thread closer=new Thread(concurrent::destroy);closer.start();closer.join(1000);check(!closer.isAlive());Probe.release.countDown();installer.join(4000);check(!installer.isAlive()&&failure.get()!=null&&concurrent.isDestroyed());
  System.out.println("PASS: production root duplicate install, constructor/install rollback, concurrent install rejection and nonblocking close during install; real state main/fallback root callback dedup and late-close; detection/network/settings components are doubles, no host transaction acceptance");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-root-lifecycle-') as tmp:
 out=Path(tmp)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java'))],check=True)
 sources=[]
 for name,content in fixtures.items():
  p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);sources.append(p)
 sources += [root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/RedPacketHooker.java',root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/RedPacketParser.java']
 pre=[p for p in sources if p.name in ('FeatureContext.java','TextUtils.java','RedPacketEffectiveRule.java')]
 subprocess.run(['javac','--release','17','-cp',tmp,'-d',tmp,*map(str,pre)],check=True)
 subprocess.run(['java','-Xmx384m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',tmp+':'+str(stdlib),'-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/RedPacketState.kt')],check=True)
 subprocess.run(['javac','--release','17','-cp',tmp+':'+str(stdlib),'-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp+':'+str(stdlib),'RootChecks'],check=True,timeout=20)
