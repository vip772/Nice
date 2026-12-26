"""Exercise actual group-monitor shared adapters and journal partitions on explicit JVM ABIs.
No Android/ART, native database, message delivery or performance acceptance is claimed.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = {
    'android/content/ContentValues.java': """package android.content;public class ContentValues {
        private final java.util.Map<String,Object> values = new java.util.HashMap<>();
        public void put(String key,String value) { values.put(key,value); }
        public boolean containsKey(String key) { return values.containsKey(key); }
        public Object get(String key) { return values.get(key); }
    }""",
    'com/tencent/wcdb/core/Database.java': 'package com.tencent.wcdb.core;public class Database{}',
    'com/nice/mm/runtime/host/HostEnvironment.java': 'package com.nice.mm.runtime.host;public class HostEnvironment{ public static void requireWorker(){} }',
    'com/nice/mm/runtime/host/HostDirectory.java': """package com.nice.mm.runtime.host;
        public class HostDirectory {
            private final Object fixture; public HostDirectory(Object fixture){this.fixture=fixture;}
            public Object writeDatabaseIdentity(){return fixture;}
        }""",
    'android/os/CancellationSignal.java': 'package android.os;public class CancellationSignal{}',
    'com/tencent/wcdb/support/CancellationSignal.java': 'package com.tencent.wcdb.support;public class CancellationSignal{}',
    'android/database/sqlite/SQLiteTransactionListener.java': 'package android.database.sqlite;public interface SQLiteTransactionListener{}',
    'com/tencent/wcdb/core/PreparedStatement.java': 'package com.tencent.wcdb.core;public class PreparedStatement{}',
    'com/tencent/wcdb/winq/Statement.java': 'package com.tencent.wcdb.winq;public class Statement{}',
    'com/tencent/wcdb/core/Handle.java': '''package com.tencent.wcdb.core;public class Handle {
        public static volatile boolean nativeActive;
        public long connection = 1L;
        private final Database db;
        public Handle(Database db){this.db=db;}
        public Database getDatabase(){return db;}
        private long acquireNativeConnectionHandle(){return connection;}
        private long getCppHandle(){return 1L;}
        private static boolean isInTransaction(long ptr){return nativeActive;}
        public PreparedStatement preparedWithMainStatement(String sql){return null;}
        public PreparedStatement preparedWithMainStatement(com.tencent.wcdb.winq.Statement sql){return null;}
        public PreparedStatement preparedWithMainStatement(Object wrong){return null;}
    }''',
    'com/tencent/wcdb/compat/SQLiteStatement.java': '''package com.tencent.wcdb.compat;public class SQLiteStatement {
        private final com.tencent.wcdb.core.Database mDB;
        private final String mSql;
        public SQLiteStatement(com.tencent.wcdb.core.Database db,String sql){mDB=db;mSql=sql;}
        private void execute(com.tencent.wcdb.core.Handle h,android.os.CancellationSignal s){}
    }''',
    'com/tencent/mm/modelbase/p0.java': 'package com.tencent.mm.modelbase;public class p0{}',
    'com/tencent/mm/modelbase/q0.java': 'package com.tencent.mm.modelbase;public class q0{}',
    'pc5/p35.java': 'package pc5;public class p35{}',
    'pc5/k4.java': 'package pc5;public class k4{}',
    'tn3/e5.java': 'package tn3;public class e5{}',
    'com/tencent/mm/plugin/messenger/foundation/a2.java': '''package com.tencent.mm.plugin.messenger.foundation;
        public class a2 {
        public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 p,pc5.p35 m,tn3.e5 e){return null;}
        public void c(pc5.k4 k,Object o,int n,pc5.p35 m,tn3.e5 e){}
    }''',
}
for package in ('android.database.sqlite', 'com.tencent.wcdb.database', 'com.tencent.wcdb.compat'):
    FIXTURES[package.replace('.', '/') + '/SQLiteDatabase.java'] = '''package PACKAGE;
        import android.content.ContentValues;public class SQLiteDatabase {
        public long insertWithOnConflict(String t,String n,ContentValues v,int c){return 1;}
        public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}
        public int delete(String t,String w,String[] a){return 1;}
        public void beginTransactionWithListener(android.database.sqlite.SQLiteTransactionListener l){}
        public void endTransaction(){}
    }'''.replace('PACKAGE', package)
compat = 'com/tencent/wcdb/compat/SQLiteDatabase.java'
FIXTURES[compat] = FIXTURES[compat].replace('public long insertWithOnConflict', '''
        private final com.tencent.wcdb.core.Database mDB = new com.tencent.wcdb.core.Database();
        private final ThreadLocal<Transaction> mTransactionStack = new ThreadLocal<>();
        public static final class Transaction {
            public final Transaction parent;
            public boolean markedSuccessful, childFailed;
            public Transaction(Transaction parent){this.parent=parent;}
        }
        public void state(Transaction state){ if(state==null)mTransactionStack.remove(); else mTransactionStack.set(state); }
        public com.tencent.wcdb.core.Database nativeDb(){return mDB;}
        public long insertWithOnConflict''')
for package, signal in (('android.database.sqlite', 'android.os'), ('com.tencent.wcdb.database', 'com.tencent.wcdb.support')):
    directory = package.replace('.', '/')
    db_source = FIXTURES[directory + '/SQLiteDatabase.java']
    FIXTURES[directory + '/SQLiteDatabase.java'] = db_source.replace('public long insertWithOnConflict', """
        private final ThreadLocal<SQLiteSession> sessions = ThreadLocal.withInitial(SQLiteSession::new);
        public SQLiteSession getThreadSession(){return sessions.get();}
        public long insertWithOnConflict""")
    FIXTURES[directory + '/SQLiteSession.java'] = ('''package PACKAGE;public class SQLiteSession {
        private Transaction mTransactionStack;
        public static final class Transaction {
            private final Transaction mParent;
            public boolean mMarkedSuccessful, mChildFailed;
            public Transaction(Transaction parent){mParent=parent;}
        }
        public void state(Transaction tx){mTransactionStack=tx;}
        private void endTransactionUnchecked(SIGNAL.CancellationSignal s,boolean yielding){}
    }'''.replace('PACKAGE', package).replace('SIGNAL', signal))

DRIVER = r'''package com.nice.mm.runtime;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.payment.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
public class GroupLeaveSharingChecks {
    static int assertions, natives;
    static final List<String> trace=new ArrayList<>();
    static void check(boolean ok){assertions++;if(!ok)throw new AssertionError("assertion "+assertions+" "+trace);}
    static FeatureInvocation call(Object result,Throwable failure){return new FeatureInvocation(){
        public Object receiver(){return this;}public int argumentCount(){return 0;}
        public Object argument(int i){throw new AssertionError();}public void argument(int i,Object v){throw new AssertionError();}
        public Object proceed()throws Throwable{natives++;trace.add("host");if(failure!=null)throw failure;return result;}
        public Object proceedWith(Object r,Object[] a)throws Throwable{return proceed();}
    };}
    static FeatureInterceptor callback(String id){return c->{trace.add(id+"+");Object value=c.proceed();trace.add(id+"-");return value;};}
    static void close(List<AutoCloseable> handles)throws Exception{for(var h:handles)h.close();}
    static void observerExit(Method target) throws Throwable {
        Map<Executable,FeatureInterceptor> physical = new HashMap<>();
        ResourceBudget budget = new ResourceBudget(128,32,9);
        List<Throwable> errors = new ArrayList<>();
        var sharing = new SharedDatabaseWrites((m, c) -> {
            check(physical.put(m, c) == null);
            return () -> physical.remove(m);
        }, budget, new ResourceBudget(64,32,8), errors::add);
        var failure = new IllegalStateException("observer");
        var late = sharing.after(target, "input_hint", c -> trace.add("late"));
        try (var peer = sharing.after(target, "member_title", c -> trace.add("peer " + c.result()));
             var faulty = sharing.after(target, "pinned_groups", c -> { throw failure; });
             var writer = sharing.subscribe(target, "group_leave_monitor", c -> {
                 Object result = c.proceed();
                 late.close(); // The current dispatch still holds the original subscription array.
                 return result;
             })) {
            trace.clear();
            Object result = target.getReturnType() == long.class ? (Object) 7L : 7;
            check(physical.get(target).invoke(call(result, null)) == result);
            check(trace.equals(List.of("host", "peer 7")) && errors.equals(List.of(failure)));
        }
        check(physical.isEmpty() && budget.used() == 0);
    }
    static void database()throws Throwable{
        for(String pkg:List.of("android.database.sqlite","com.tencent.wcdb.database","com.tencent.wcdb.compat")){
            Class<?> owner=Class.forName(pkg+".SQLiteDatabase");
            for(Method target:owner.getDeclaredMethods()){
                if(!SharedDatabaseWrites.accepts(target,"group_leave_monitor"))continue;
                observerExit(target);
                for(int round=0;round<20;round++)for(boolean reverse:new boolean[]{false,true}){
                    Map<Executable,FeatureInterceptor> physical=new HashMap<>();
                    // Nine direct DML consumers; production uses one declared partition per feature.
                    ResourceBudget budget=new ResourceBudget(128,32,9),payment=new ResourceBudget(64,32,8);
                    List<Throwable> errors=new ArrayList<>();
                    var sharing=new SharedDatabaseWrites((m,c)->{check(physical.put(m,c)==null);return ()->physical.remove(m);},budget,payment,errors::add);
                    List<String> mods=new ArrayList<>(List.of("auto_redpacket","group_leave_monitor"));
                    if(target.getName().startsWith("update")){mods.add("anti_recall");mods.add("sns_anti_recall");}
                    String roster=ScriptPluginSettings.ID;
                    boolean script=SharedDatabaseWrites.acceptsScriptRoster(target,roster);
                    check(script!=target.getName().equals("delete")&&!SharedDatabaseWrites.accepts(target,roster));
                    if(script)mods.add(roster);
                    if(reverse)Collections.reverse(mods);
                    Map<String,AutoCloseable> subscriptions=new HashMap<>();
                    for(String id:mods)subscriptions.put(id,id.equals(roster)
                            ?sharing.subscribeScriptRoster(target,id,callback(id)):sharing.subscribe(target,id,callback(id)));
                    List<AutoCloseable> readers=new ArrayList<>();
                    for(String id:(target.getName().equals("delete")?List.of("member_title","pinned_groups","input_hint"):List.of("member_title","pinned_groups","input_hint","group_rename_monitor")))readers.add(sharing.after(target,id,c->{trace.add(id);check(((Number)c.result()).intValue()==1);try{c.proceed();throw new AssertionError();}catch(UnsupportedOperationException expected){check(true);}catch(Throwable t){throw new AssertionError(t);}}));
                    trace.clear();int before=natives;Object value=physical.get(target).invoke(call(1,null));
                    check(value.equals(1)&&natives==before+1&&physical.size()==1&&errors.isEmpty());
                    check(trace.indexOf("auto_redpacket+")<trace.indexOf("group_leave_monitor+"));
                    check(trace.indexOf("group_leave_monitor-")<trace.indexOf("input_hint"));
                    check(trace.indexOf("input_hint")<trace.indexOf("pinned_groups")&&trace.indexOf("pinned_groups")<trace.indexOf("member_title"));
                    if(script){
                        check(trace.indexOf("group_leave_monitor+")<trace.indexOf(roster+"+")
                                &&trace.indexOf(roster+"-")<trace.indexOf("group_leave_monitor-"));
                        subscriptions.remove(roster).close();trace.clear();before=natives;
                        physical.get(target).invoke(call(1,null));
                        check(natives==before+1&&!trace.contains(roster+"+")&&trace.contains("group_leave_monitor+"));
                        subscriptions.put(roster,sharing.subscribeScriptRoster(target,roster,callback(roster)));
                    }
                    subscriptions.remove("group_leave_monitor").close();trace.clear();before=natives;
                    physical.get(target).invoke(call(1,null));check(natives==before+1&&!trace.contains("group_leave_monitor+")&&trace.contains("auto_redpacket+"));
                    subscriptions.put("group_leave_monitor",sharing.subscribe(target,"group_leave_monitor",callback("group_leave_monitor")));
                    subscriptions.remove("auto_redpacket").close();trace.clear();physical.get(target).invoke(call(1,null));check(trace.contains("group_leave_monitor+")&&!trace.contains("auto_redpacket+"));
                    trace.clear();
                    Throwable host=new IllegalStateException("host");before=natives;try{physical.get(target).invoke(call(null,host));throw new AssertionError();}catch(Throwable got){check(got==host&&natives==before+1);}
                    check(errors.isEmpty() && Collections.disjoint(trace, List.of("input_hint", "pinned_groups", "member_title", "group_rename_monitor")));
                    close(readers);close(new ArrayList<>(subscriptions.values()));check(budget.used()==0&&payment.used()==0&&physical.isEmpty());
                }
            }
        }
    }
    static List<Method> transactionTargets()throws Exception{
        List<Method> methods=new ArrayList<>();
        for(String name:List.of("com.tencent.wcdb.compat.SQLiteDatabase","com.tencent.wcdb.compat.SQLiteStatement","com.tencent.wcdb.core.Handle","com.tencent.wcdb.database.SQLiteSession","android.database.sqlite.SQLiteSession"))
            for(Method m:Class.forName(name).getDeclaredMethods())if(SharedGroupTransactionTargets.accepts(m,"group_leave_monitor"))methods.add(m);
        check(methods.size()==7);return methods;
    }
    static void transactions()throws Throwable{
        for(Method target:transactionTargets())for(int round=0;round<20;round++)for(boolean reverse:new boolean[]{false,true}){
            Map<Executable,FeatureInterceptor> physical=new HashMap<>();ResourceBudget budget=new ResourceBudget(64,32,8);List<Throwable> errors=new ArrayList<>();boolean[] failClose={false};
            var sharing=new SharedChatBindings((m,c)->{check(physical.put(m,c)==null);return ()->{if(failClose[0])throw new IllegalStateException("unhook");physical.remove(m);};},budget,errors::add,SharedGroupTransactionTargets::acceptsManaged,7,SharedGroupTransactionTargets::order);
            String roster=ScriptPluginSettings.ID;
            check(SharedGroupTransactionTargets.acceptsScriptRoster(target,roster)&&!SharedGroupTransactionTargets.accepts(target,roster));
            List<String> ids=reverse?List.of(roster,"group_leave_monitor","auto_redpacket"):List.of("auto_redpacket","group_leave_monitor",roster);
            Map<String,AutoCloseable> subs=new HashMap<>();for(String id:ids)subs.put(id,sharing.subscribe(target,id,callback(id)));
            trace.clear();int before=natives;Object value=physical.get(target).invoke(call(1,null));
            check(value.equals(1)&&natives==before+1&&trace.equals(List.of("auto_redpacket+","group_leave_monitor+",roster+"+","host",roster+"-","group_leave_monitor-","auto_redpacket-"))&&errors.isEmpty());
            subs.remove(roster).close();trace.clear();physical.get(target).invoke(call(1,null));
            check(!trace.contains(roster+"+")&&trace.contains("group_leave_monitor+")&&trace.contains("auto_redpacket+"));
            String first=reverse?"auto_redpacket":"group_leave_monitor",last=reverse?"group_leave_monitor":"auto_redpacket";
            subs.get(first).close();trace.clear();physical.get(target).invoke(call(1,null));check(trace.contains(last+"+")&&!trace.contains(first+"+"));
            failClose[0]=true;try{subs.get(last).close();throw new AssertionError();}catch(IllegalStateException expected){check(budget.used()==1&&physical.size()==1);}
            try{sharing.subscribe(target,first,callback(first));throw new AssertionError();}catch(RejectedExecutionException expected){check(budget.used()==1);}
            trace.clear();before=natives;physical.get(target).invoke(call(1,null));check(natives==before+1&&trace.equals(List.of("host")));
            failClose[0]=false;subs.get(last).close();check(budget.used()==0&&physical.isEmpty());
            AutoCloseable renewed=sharing.subscribe(target,last,callback(last));Throwable host=new IllegalStateException("host");before=natives;
            try{physical.get(target).invoke(call(null,host));throw new AssertionError();}catch(Throwable got){check(got==host&&natives==before+1);}
            renewed.close();check(budget.used()==0);
        }
    }
    static void messages()throws Throwable{
        Class<?> owner=Class.forName("com.tencent.mm.plugin.messenger.foundation.a2");
        for(Method target:owner.getDeclaredMethods()){
            check(SharedPaymentMessages.accepts(target,"group_leave_monitor")==target.getName().equals("b"));
            for(int round=0;round<20;round++)for(boolean reverse:new boolean[]{false,true}){
                Map<Executable,FeatureInterceptor> physical=new HashMap<>();ResourceBudget budget=new ResourceBudget(128,32,8),payment=new ResourceBudget(64,32,8);List<Throwable> errors=new ArrayList<>();
                var sharing=new SharedPaymentMessages((m,c)->{check(physical.put(m,c)==null);return ()->physical.remove(m);},budget,payment,errors::add);
                List<String> ids=new ArrayList<>(List.of("auto_redpacket","auto_transfer","script_plugins","auto_cache","custom_notification","real_name_tail","group_leave_monitor"));if(reverse)Collections.reverse(ids);
                Map<String,AutoCloseable> subs=new HashMap<>();for(String id:ids)if(SharedPaymentMessages.accepts(target,id))subs.put(id,sharing.subscribe(target,id,callback(id)));
                trace.clear();int before=natives;physical.get(target).invoke(call(1,null));check(natives==before+1&&errors.isEmpty());for(String id:subs.keySet())check(trace.contains(id+"+")&&trace.contains(id+"-"));
                var removed=subs.remove("group_leave_monitor");if(removed!=null){removed.close();trace.clear();physical.get(target).invoke(call(1,null));check(!trace.contains("group_leave_monitor+")&&trace.contains("auto_redpacket+"));}
                close(new ArrayList<>(subs.values()));check(budget.used()==0&&payment.used()==0&&physical.isEmpty());
            }
        }
    }
    static void partitions(){
        Object db=new Object(),root=new Object();var group=PaymentTransactionCapacity.groupLeaveMonitor();
        for(int round=0;round<20;round++){
            var wrapper=new PaymentCommitBuffer(group);var sql=new PaymentSqlTransactions(group);var red=new PaymentCommitBuffer();var redSql=new PaymentSqlTransactions();
            wrapper.add(db,root,512*1024,()->{});sql.succeeded(db,PaymentSqlTransactions.parse("BEGIN"));
            try{sql.add(db,1,()->{});throw new AssertionError();}catch(RejectedExecutionException expected){check(true);}
            red.add(db,root,2*1024*1024,()->{});redSql.succeeded(db,PaymentSqlTransactions.parse("BEGIN"));check(redSql.add(db,2*1024*1024,()->{}));
            wrapper.close();check(sql.add(db,512*1024,()->{}));sql.close();red.close();redSql.close();
            check(group.bytes().used()==0&&group.events().used()==0&&group.transactions().used()==0);
        }
    }
    public static void main(String[] args)throws Throwable{
        database();transactions();messages();partitions();
        System.out.println("PASS group sharing: "+assertions+" assertions; all nine DML targets/all direct owners, seven transaction targets, both AddMsg targets, 20 generations/two enable orders, independent close, native-once/failure, failed unhook debt/retry, group/legacy capacity isolation; explicit JVM host ABIs");
    }
}'''

if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix='nice-group-sharing-') as tmp:
        work=Path(tmp)
        generated=[]
        for name,content in {**FIXTURES,'com/nice/mm/runtime/GroupLeaveSharingChecks.java':DRIVER}.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);generated.append(p)
        actual=[*sorted((ROOT/'core/src/main/java').rglob('*.java'))]
        actual += [RUNTIME/name for name in ('SharedDatabaseWrites.java','SharedPaymentMessages.java','SharedChatBindings.java','SharedGroupTransactionTargets.java','host/payment/PaymentTransactionCapacity.java','host/payment/PaymentCommitBuffer.java','host/payment/PaymentSqlTransactions.java')]
        actual += [RUNTIME/name for name in ('host/payment/PaymentWhereIdentity.java', 'host/groupleave/GroupLeaveDatabaseObserver.java')]
        generated.append(ROOT/'scripts/fixtures/group-roster/PlRoomCommitChecks.java')
        subprocess.run(['javac','--release','17','-d',tmp,*map(str,actual+generated)],check=True,timeout=120)
        subprocess.run(['java','-cp',tmp,'com.nice.mm.runtime.GroupLeaveSharingChecks'],check=True,timeout=60)
        subprocess.run(['java','-cp',tmp,'com.nice.mm.runtime.PlRoomCommitChecks'],check=True,timeout=60)
