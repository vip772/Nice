"""Real group-leave installer lifecycle regression.

This compiles the production GroupLeaveMonitorFeature and GroupLeaveMonitorRuntime against
small explicit host/Android/database child-adapter doubles. FeatureRegistry, FeatureContext,
FeatureController, ResourceScope, TaskOwner, BudgetCache and the current GroupLeave definition
remain production sources. The child doubles make the construction deterministic; this is not a
3180 database/ART/R8 or RuntimeServices shared-adapter validation.
"""
from pathlib import Path
import subprocess
import tempfile
import json

ROOT = Path(__file__).resolve().parents[1]

FIXTURES = {
    'android/content/Context.java': r'''package android.content;
public class Context {
  public Context getApplicationContext(){return this;}
  public ContentResolver getContentResolver(){return new ContentResolver();}
  public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}
}''',
    'android/app/Application.java': r'''package android.app;
public class Application extends android.content.Context {
  public ClassLoader getClassLoader(){return getClass().getClassLoader();}
}''',
    'android/content/ContentResolver.java': r'''package android.content;
public class ContentResolver {
  public android.os.Bundle call(android.net.Uri uri,String method,String arg,android.os.Bundle extras){
    android.os.Bundle b=new android.os.Bundle(); b.putBoolean("ok",true); return b;
  }
}''',
    'android/net/Uri.java': 'package android.net; public class Uri { public static Uri parse(String s){return new Uri();} }',
    'android/os/Bundle.java': r'''package android.os;
import java.util.*;
public class Bundle {
  private final Map<String,Object> values=new HashMap<>();
  public void putBoolean(String k,boolean v){values.put(k,v);} public boolean getBoolean(String k,boolean d){Object v=values.get(k);return v instanceof Boolean?(Boolean)v:d;}
  public void putString(String k,String v){values.put(k,v);} public String getString(String k){Object v=values.get(k);return v==null?null:String.valueOf(v);} public String getString(String k,String d){String v=getString(k);return v==null?d:v;}
  public void putInt(String k,int v){values.put(k,v);} public int getInt(String k,int d){Object v=values.get(k);return v instanceof Number?((Number)v).intValue():d;}
}''',
    'android/os/SystemClock.java': 'package android.os; public class SystemClock { public static long elapsedRealtime(){return System.nanoTime()/1000000L;} }',
    'com/tencent/mm/modelbase/q0.java': 'package com.tencent.mm.modelbase; public class q0 { public com.tencent.mm.storage.e9 a; }',
    'com/tencent/mm/storage/e9.java': r'''package com.tencent.mm.storage;
public class e9 { public String field_talker,field_content; public int field_isSend,field_type; }''',
    'com/nice/mm/runtime/host/HostEnvironment.java': r'''package com.nice.mm.runtime.host;
public record HostEnvironment(String process,long version,ClassLoader loader) {
  public static volatile String testProcess="com.tencent.mm"; public static volatile long testVersion=3180L;
  public static void requireWorker(){}
  public static HostEnvironment capture(android.app.Application a){return new HostEnvironment(testProcess,testVersion,a.getClassLoader());}
}''',
    'com/nice/mm/runtime/host/HostDomains.java': r'''package com.nice.mm.runtime.host;
import com.nice.mm.core.host.CapabilityKey;
public final class HostDomains { private HostDomains(){} public static final CapabilityKey<HostDirectory> DIRECTORY=new CapabilityKey<>("host.directory.v1",HostDirectory.class); }''',
    'com/nice/mm/runtime/host/HostDirectory.java': r'''package com.nice.mm.runtime.host;
import java.util.*;
public class HostDirectory implements AutoCloseable {
  public record RealTailContact(int gender,String region){}
  private boolean closed; public static int opens,closes;
  public HostDirectory(){opens++;}
  public String account(){if(closed)throw new IllegalStateException("directory closed");return "acct-1";}
  public Object databaseIdentity(){return new Object();}
  public Object writeDatabaseIdentity(){return new Object();}
  public List<String> groups(){return List.of();}
  public String memberDisplayName(String r,String m){return m;}
  public String groupTitle(String r){return "Room";}
  public String avatarUrl(String m){return "";}
  public RealTailContact realTailContact(String m){return new RealTailContact(0,"");}
  public void close(){if(!closed){closed=true;closes++;}}
}''',
    'com/nice/mm/runtime/host/groupleave/GroupLeaveMembershipProvider.java': r'''package com.nice.mm.runtime.host.groupleave;
import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.HostDirectory;import java.util.*;
public class GroupLeaveMembershipProvider implements AutoCloseable {
  public record ContactNames(String nickname,String remark){}
  public static volatile boolean blockGroups; public static volatile boolean entered; public static volatile boolean releaseGroups;
  private boolean closed; private final FeatureContext feature; private final HostDirectory directory;
  public GroupLeaveMembershipProvider(FeatureContext f,HostDirectory d){feature=f;directory=d;}
  public List<String> groups() {
    if(blockGroups){entered=true; while(!releaseGroups){try{Thread.sleep(2);}catch(InterruptedException ignored){}}}
    return List.of();
  }
  public void verifyCurrent(){if(closed||!feature.isActive())throw new java.util.concurrent.RejectedExecutionException("provider closed");}
  public ContactNames contactNames(String m){verifyCurrent();return new ContactNames("","");}
  public GroupLeaveMembershipRuntime.Snapshot read(String group){verifyCurrent();return null;}
  public void close(){closed=true;}
  public static void reset(){blockGroups=false;entered=false;releaseGroups=false;}
}''',
    'com/nice/mm/runtime/host/groupleave/GroupLeaveNoticeRuntime.java': r'''package com.nice.mm.runtime.host.groupleave;
import com.nice.mm.core.feature.*;import com.nice.mm.runtime.host.*;import java.util.*;
public class GroupLeaveNoticeRuntime implements AutoCloseable {
  private boolean closed;
  public GroupLeaveNoticeRuntime(FeatureContext f,android.app.Application a)throws Exception {
    f.capability(HostDomains.DIRECTORY); f.listen(() -> this); f.<String,Object>cache().put("notice-state",this,384L*1024L);
  }
  public void onMemberSnapshot(String r,List<String> m,Map<String,String> n){}
  public void rememberMemberDisplay(String r,String m,String n){}
  public String observedMemberName(String r,String m){return "";}
  public void onMemberLeft(String r,String m){}
  public void onMemberJoined(String r,String m,String i){}
  public void onRoomDataChanged(String r,Map<String,String> i){}
  public void clearPendingInviteDetails(String r){}
  public void onObservedInviteMessage(String r,String s,String c,String x){}
  public void close(){closed=true;}
}''',
    'com/nice/mm/runtime/host/groupleave/GroupLeaveReplyRuntime.java': r'''package com.nice.mm.runtime.host.groupleave;
import com.nice.mm.core.feature.*;import com.nice.mm.core.lifecycle.*;import com.nice.mm.runtime.host.*;import java.util.*;import java.util.function.Consumer;
public class GroupLeaveReplyRuntime implements DeferredCleanup {
  public record MemberInfo(String userName,String groupNickname,String realNameTail,String gender,String region,String groupName,String avatarUrl){}
  @FunctionalInterface public interface MemberInfoResolver { MemberInfo resolve(String g,String m,String s)throws Exception; }
  public static volatile boolean failConstruction; private boolean closed; private final BudgetCache<String,Object> cache;
  public GroupLeaveReplyRuntime(FeatureContext f,android.content.Context a,long v,ClassLoader l,Map<String,Object> c,MemberInfoResolver r,Consumer<Throwable> e)throws Exception {
    cache=f.cache(this); f.own(this); f.capability(HostDomains.DIRECTORY); cache.put("reply",this,64L*1024L);
    if(failConstruction)throw new IllegalStateException("reply fixture install failure");
  }
  public boolean onMemberChange(String t,String g,String m,String s){return false;}
  public void close(){closed=true;}
  public boolean cleanupComplete(){return closed;}
}''',
    'com/nice/mm/runtime/host/groupleave/GroupLeaveDatabaseObserver.java': r'''package com.nice.mm.runtime.host.groupleave;
import com.nice.mm.core.feature.*;import com.nice.mm.runtime.host.*;import java.lang.reflect.*;import java.util.function.Consumer;
public class GroupLeaveDatabaseObserver implements AutoCloseable {
  public record Change(String roomId,String rowId,boolean memberListChanged,boolean roomDataChanged,boolean deleted){}
  public static volatile boolean failInstall; public static volatile GroupLeaveDatabaseObserver last;
  private final FeatureContext feature; private final Consumer<Change> listener; private boolean closed;
  public GroupLeaveDatabaseObserver(FeatureContext f,HostDirectory d,ClassLoader l,Consumer<Change> x)throws Exception {feature=f;listener=x;last=this;f.own(this);}
  public void install()throws Exception {
    feature.modify(DatabaseHooks.class.getDeclaredMethod("write"),c->c.proceed());
    if(failInstall)throw new IllegalStateException("observer fixture install failure");
  }
  public void emit(){listener.accept(new Change("room@chatroom","row",true,false,false));}
  public void close(){closed=true;}
  public static final class DatabaseHooks { public static Object write(){return null;} }
}''',
    'com/nice/mm/runtime/host/payment/PaymentMessagePayload.java': r'''package com.nice.mm.runtime.host.payment;
import com.nice.mm.core.feature.*;import java.lang.reflect.*;
public class PaymentMessagePayload {
  public PaymentMessagePayload(long v,ClassLoader l){}
  public Method resultEntryPoint()throws Exception{return MessageHooks.class.getDeclaredMethod("accept",Object.class);}
  public Object unwrap(Object v){return v;} public String content(Object v){return "";} public String from(Object v){return "";}
  public static final class MessageHooks { public static Object accept(Object v){return v;} }
}''',
    'com/nice/mm/runtime/host/realtail/RealNameTailPersistence.java': r'''package com.nice.mm.runtime.host.realtail;
import com.nice.mm.core.realtail.GroupRealNameTailStore;
public class RealNameTailPersistence { public RealNameTailPersistence(android.content.Context c,String a){} public void restore(GroupRealNameTailStore s){} }''',
    'com/nice/mm/runtime/config/ConfigStore.java': 'package com.nice.mm.runtime.config; public final class ConfigStore { public static final android.net.Uri URI=android.net.Uri.parse("content://nice/config"); }',
    'com/nice/mm/core/InstallerChecks.java': r'''package com.nice.mm.core;
import com.nice.mm.core.config.*;import com.nice.mm.core.feature.*;import com.nice.mm.core.host.*;import com.nice.mm.core.lifecycle.*;import com.nice.mm.runtime.features.groupleave.GroupLeaveMonitorFeature;import com.nice.mm.runtime.host.HostDirectory;import com.nice.mm.runtime.host.HostDomains;import com.nice.mm.runtime.host.groupleave.*;import com.nice.mm.runtime.host.HostEnvironment;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
public class InstallerChecks {
 static int assertions; static long maxHandles,maxOwned,maxBytes,maxEntries,maxTasks; static int maxPhysical; static String maxSnapshot=""; static synchronized void capture(Services s,String where){long h=s.handles.used(),o=s.owned.used(),b=s.bytes.used(),e=s.entries.used(),t=s.owners.values().stream().mapToLong(TaskOwner::size).sum();int p=s.physical.total();if(h>maxHandles||o>maxOwned||b>maxBytes||e>maxEntries||t>maxTasks||p>maxPhysical){maxHandles=Math.max(maxHandles,h);maxOwned=Math.max(maxOwned,o);maxBytes=Math.max(maxBytes,b);maxEntries=Math.max(maxEntries,e);maxTasks=Math.max(maxTasks,t);maxPhysical=Math.max(maxPhysical,p);maxSnapshot=where+" "+s.usage();}} static void check(boolean ok,String why){assertions++;if(!ok)throw new AssertionError(why);}
 static final FeatureDefinition DEF=FeatureDefinitions.all().stream().filter(d->d.id().equals(GroupLeaveMonitorSettings.ID)).findFirst().orElseThrow();
 static final ConfigSchema SCHEMA=FeatureDefinitions.schema(List.of(DEF));
 static final class Physical { final Map<Executable,Integer> active=new HashMap<>(); synchronized AutoCloseable add(Executable m){active.merge(m,1,Integer::sum);return ()->{synchronized(this){int n=active.getOrDefault(m,0)-1;if(n<=0)active.remove(m);else active.put(m,n);}};} synchronized int total(){return active.values().stream().mapToInt(Integer::intValue).sum();} }
 static final class Services implements FeatureResources,AutoCloseable {
   final Physical physical; final boolean rejectCapacity,rejectCache,rejectModify,failCapability; final HostCapabilities caps=new HostCapabilities(4,4);
   final ResourceBudget handles,owned,bytes,entries; final SharedTasks tasks; final Map<String,TaskOwner> owners=new HashMap<>(); final List<Throwable> errors=new ArrayList<>(); final AtomicInteger recovery=new AtomicInteger();
   Services(){this(new Physical(),false,false,false,false);} Services(Physical p,boolean cap,boolean cache,boolean modify,boolean capability){physical=p;rejectCapacity=cap;rejectCache=cache;rejectModify=modify;failCapability=capability;long b=cap?1L:GroupLeaveMonitorSettings.STATE_BYTES;handles=new ResourceBudget(Map.of(DEF.id(),(long)DEF.budget().handles()));owned=new ResourceBudget(Map.of(DEF.id(),(long)DEF.budget().ownedHandles()));bytes=new ResourceBudget(Map.of(DEF.id(),b));entries=new ResourceBudget(Map.of(DEF.id(),(long)DEF.budget().cacheEntries()));tasks=new SharedTasks(2,Map.of(DEF.id(),(long)DEF.budget().taskSlots()));caps.register(HostDomains.DIRECTORY,()->{if(failCapability)throw new IllegalStateException("directory fixture unavailable");return new HostDirectory();});}
   public <T extends AutoCloseable> CapabilityLease<T> capability(CapabilityKey<T> k)throws Exception{CapabilityLease<T> lease=caps.acquire(k);capture(this,"capability");return lease;}
   public void validateDefinition(FeatureDefinition d){check(d.budget().equals(DEF.budget()),"current group definition budget used");}
   public TaskOwner tasks(String id,java.util.function.Consumer<Throwable> e){TaskOwner o=tasks.open(id,DEF.budget().taskSlots(),e);owners.put(id,o);capture(this,"task-owner");return o;}
   public <K,V> BudgetCache<K,V> cache(String id){if(rejectCache)throw new RejectedExecutionException("fixture cache rejection");return new BudgetCache<>(bytes,entries,id,DEF.budget().cacheEntries());}
   public AutoCloseable own(String id,AutoCloseable h)throws Exception {AutoCloseable hp=handles.reserve(id,1),op;try{op=owned.reserve(id,1);}catch(Throwable x){hp.close();try{h.close();}catch(Throwable y){x.addSuppressed(y);}throw x;}capture(this,"owned");return new DeferredCleanup(){boolean done;public synchronized void close()throws Exception{if(done)return;h.close();if(h instanceof DeferredCleanup d&&!d.cleanupComplete())return;hp.close();op.close();done=true;}public synchronized boolean cleanupComplete(){return done;}};}
   public AutoCloseable modify(Executable m,String id,FeatureInterceptor cb)throws Exception{if(rejectModify)throw new RejectedExecutionException("fixture modify rejection");AutoCloseable p=physical.add(m);capture(this,"physical-modify");return ()->{p.close();};}
   public AutoCloseable observe(Executable m,String id,java.util.function.Consumer<Executable> c){return ()->{};}
   public void requestReinstallation(String id){recovery.incrementAndGet();}
   public void close(){caps.close();tasks.close();}
   void awaitIdle()throws Exception{capture(this,"await-start");long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);for(;;){boolean empty=owners.values().stream().allMatch(o->o.size()==0);if(empty){capture(this,"await-idle");return;}if(System.nanoTime()>until)throw new AssertionError("task exit timeout");Thread.yield();}}
   String usage(){return "handles="+handles.used()+",owned="+owned.used()+",bytes="+bytes.used()+",entries="+entries.used()+",physical="+physical.total()+",tasks="+owners.values().stream().mapToInt(TaskOwner::size).sum();}
 }
 static Map<String,Object> values(boolean enabled,boolean invite,boolean reply){Map<String,Object> v=new TreeMap<>(SCHEMA.defaults());v.put(GroupLeaveMonitorSettings.ENABLED.id(),enabled);v.put(GroupLeaveMonitorSettings.INVITE_DETAIL_ENABLE.id(),invite);v.put(GroupLeaveMonitorSettings.REPLY_ENABLE.id(),reply);return v;}
 static FeatureRegistry registry(Services s,String process,List<Throwable> errors){FeatureRegistry r=new FeatureRegistry(SCHEMA,s,process,errors::add);r.register(DEF,c->GroupLeaveMonitorFeature.install(c,new android.app.Application()));return r;}
 static void applySupported(Services s,Map<String,Object> v)throws Exception{List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,"com.tencent.mm",e)){r.apply(v,3180L);check(r.states().get(DEF.id()).equals("ENABLED"),"supported activation installs");r.apply(values(false,false,false),3180L);s.awaitIdle();check(r.states().get(DEF.id()).equals("DISABLED"),"one normal close reaches DISABLED");check(s.handles.used()==0&&s.owned.used()==0&&s.bytes.used()==0&&s.entries.used()==0&&s.physical.total()==0,"normal close releases fixture budgets");} }
 static void combinations()throws Exception{for(int mask=0;mask<8;mask++){Services s=new Services();Map<String,Object> v=values((mask&1)!=0,(mask&2)!=0,(mask&4)!=0);List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,"com.tencent.mm",e)){r.apply(v,3180L);String state=r.states().get(DEF.id());if(mask==0)check(state.equals("DISABLED"),"all-off stays disabled");else{check(state.equals("ENABLED"),"activation combination "+mask);r.apply(values(false,false,false),3180L);s.awaitIdle();check(state.equals("ENABLED")&&r.states().get(DEF.id()).equals("DISABLED"),"combination cleanup "+mask);}}s.awaitIdle();check(s.handles.used()==0&&s.owned.used()==0&&s.bytes.used()==0,"combination budgets clear "+mask);}}
 static void hostGates()throws Exception{for(boolean process:new boolean[]{false,true}){Services s=new Services();List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,process?"com.tencent.mm":"com.tencent.mm:tools",e)){r.apply(values(true,false,false),process?3180L:3180L);check(r.states().get(DEF.id()).equals(process?"ENABLED":"UNSUPPORTED"),"process gate");}s.awaitIdle();check(s.bytes.used()==0,"process gate no retained budget");}Services s=new Services();List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,"com.tencent.mm",e)){r.apply(values(true,false,false),3179L);check(r.states().get(DEF.id()).equals("UNSUPPORTED"),"version gate");}s.awaitIdle();check(s.bytes.used()==0,"version gate no budget");}
 static void failures()throws Exception{List<Services> all=new ArrayList<>();try{for(int mode=0;mode<5;mode++){GroupLeaveReplyRuntime.failConstruction=mode==0;GroupLeaveDatabaseObserver.failInstall=mode==1;Services s=new Services(new Physical(),mode==2,false,mode==3,mode==4);all.add(s);List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,"com.tencent.mm",e)){r.apply(values(true,false,mode==0),3180L);check(!r.states().get(DEF.id()).equals("ENABLED"),"failure mode rejected "+mode);}s.awaitIdle();check(s.handles.used()==0&&s.owned.used()==0&&s.bytes.used()==0&&s.entries.used()==0&&s.physical.total()==0,"failure rollback "+mode);}}finally{GroupLeaveReplyRuntime.failConstruction=false;GroupLeaveDatabaseObserver.failInstall=false;for(Services s:all)s.close();}}
 static void cycles()throws Exception{Services s=new Services();List<Throwable> e=new ArrayList<>();try(FeatureRegistry r=registry(s,"com.tencent.mm",e)){for(int i=0;i<24;i++){r.apply(values(true,i%2==0,i%3==0),3180L);check(r.states().get(DEF.id()).equals("ENABLED"),"cycle enable "+i);r.apply(values(false,false,false),3180L);s.awaitIdle();check(r.states().get(DEF.id()).equals("DISABLED"),"cycle disable "+i);check(s.handles.used()==0&&s.owned.used()==0&&s.bytes.used()==0,"cycle budgets "+i);}}s.close();}
 static void actualExitAndLate()throws Exception{GroupLeaveMembershipProvider.reset();GroupLeaveMembershipProvider.blockGroups=true;Services s=new Services();List<Throwable> e=new ArrayList<>();FeatureRegistry r=registry(s,"com.tencent.mm",e);r.apply(values(true,false,false),3180L);long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(!GroupLeaveMembershipProvider.entered&&System.nanoTime()<deadline)Thread.yield();check(GroupLeaveMembershipProvider.entered,"reconcile worker entered");r.close();check(s.bytes.used()>0&&s.handles.used()>0,"queue/cache retained through actual worker exit");GroupLeaveMembershipProvider.releaseGroups=true;s.awaitIdle();r.close();check(r.states().get(DEF.id()).equals("DISABLED"),"retry after actual exit reaches disabled");check(s.bytes.used()==0&&s.handles.used()==0,"actual exit releases all debt");GroupLeaveMembershipProvider.reset();s.close();
   Services late=new Services();List<Throwable> le=new ArrayList<>();FeatureRegistry lr=registry(late,"com.tencent.mm",le);lr.apply(values(true,false,false),3180L);late.awaitIdle();GroupLeaveDatabaseObserver observer=GroupLeaveDatabaseObserver.last;lr.close();observer.emit();check(le.isEmpty(),"late database callback is generation guarded");late.close();
 }
 static void independentSharing()throws Exception{for(boolean reverse:new boolean[]{false,true}){Physical p=new Physical();Services a=new Services(p,false,false,false,false),b=new Services(p,false,false,false,false);List<Throwable> ea=new ArrayList<>(),eb=new ArrayList<>();FeatureRegistry ra=registry(a,"com.tencent.mm",ea),rb=registry(b,"com.tencent.mm",eb);if(reverse){rb.apply(values(true,false,false),3180L);ra.apply(values(true,false,false),3180L);}else{ra.apply(values(true,false,false),3180L);rb.apply(values(true,false,false),3180L);}a.awaitIdle();b.awaitIdle();check(p.total()>0,"bidirectional shared physical subscriptions");if(reverse){ra.close();check(rb.states().get(DEF.id()).equals("ENABLED")&&p.total()>0,"A close preserves B");rb.close();}else{rb.close();check(ra.states().get(DEF.id()).equals("ENABLED")&&p.total()>0,"B close preserves A");ra.close();}a.close();b.close();check(p.total()==0,"shared physical closes after both owners");}}
 public static void main(String[] args)throws Exception{combinations();hostGates();failures();cycles();actualExitAndLate();independentSharing();System.out.println("PASS installer: "+assertions+" assertions; 8 activation combinations, process/version gates, partial rollback, 24 enable/disable cycles, bidirectional physical-sharing fixture, independent close, capacity rejection, late callback guard, and actual-exit deferred accounting");System.out.println("CAPTURED peak fixture budgets: handles="+maxHandles+", owned="+maxOwned+", cacheBytes="+maxBytes+", cacheEntries="+maxEntries+", physicalModifications="+maxPhysical+", taskOwnerSize="+maxTasks+"; sample="+maxSnapshot);System.out.println("LIMITATION child doubles: HostDirectory/Notice/Observer/Reply/PaymentMessagePayload/RealTailPersistence; production RuntimeServices shared adapters, WCDB/SQLite, Android ART/R8, UI/message delivery and measured RAM are not established");}}
'''
}

sources = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
sources += [
    ROOT / 'runtime/src/main/java/com/nice/mm/runtime/features/groupleave/GroupLeaveMonitorFeature.java',
    ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveMonitorRuntime.java',
    ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveMembershipRuntime.java',
]

with tempfile.TemporaryDirectory(prefix='nice-group-leave-installer-') as temp:
    out = Path(temp)
    generated = []
    for name, text in FIXTURES.items():
        path = out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        generated.append(path)
    subprocess.run(['javac', '--release', '17', '-sourcepath', '', '-d', str(out),
                    *map(str, sources), *map(str, generated)], cwd=ROOT, check=True, timeout=120)
    run = subprocess.run(['java', '-cp', str(out), 'com.nice.mm.core.InstallerChecks'],
                         cwd=ROOT, text=True, stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT, timeout=90)
    print(run.stdout, end='')
    if run.returncode:
        raise subprocess.CalledProcessError(run.returncode, run.args)
