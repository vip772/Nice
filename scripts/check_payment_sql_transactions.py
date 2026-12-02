"""Production raw SQL journal on JVM; SQLite savepoint semantics cross-checked with stdlib sqlite3.
No host hook or native connection validation is claimed.
"""
from pathlib import Path
import subprocess, tempfile, sqlite3
root=Path(__file__).resolve().parents[1]
program=r'''import com.nice.mm.runtime.host.payment.PaymentSqlTransactions;
import java.util.*;
public class SqlChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static void sql(PaymentSqlTransactions j,Object db,String s){j.succeeded(db,PaymentSqlTransactions.parse(s));}
 public static void main(String[] args)throws Exception {
  Object db=new Object();List<String> out=new ArrayList<>();var j=new PaymentSqlTransactions();
  check(!j.add(db,32,()->out.add("outside")));
  sql(j,db,"/* start */ BEGIN IMMEDIATE TRANSACTION;");check(j.active(db));
  j.add(db,32,()->out.add("a"));sql(j,db,"SAVEPOINT x");j.add(db,32,()->out.add("b"));
  sql(j,db,"SAVEPOINT y");j.add(db,32,()->out.add("c"));sql(j,db,"ROLLBACK TO SAVEPOINT X");
  j.add(db,32,()->out.add("d"));sql(j,db,"RELEASE x");check(out.isEmpty());sql(j,db,"END;");
  check(out.equals(List.of("a","d"))&&!j.active(db));
  sql(j,db,"SAVEPOINT 'outer'");j.add(db,32,()->out.add("e"));sql(j,db,"SAVEPOINT inner");
  j.add(db,32,()->out.add("f"));sql(j,db,"RELEASE inner");check(out.size()==2);sql(j,db,"RELEASE 'outer'");check(out.size()==4);
  sql(j,db,"BEGIN");j.add(db,32,()->out.add("rollback"));sql(j,db,"ROLLBACK");check(out.size()==4);
  sql(j,db,"BEGIN");j.add(db,32,()->out.add("discard"));j.discard(db);sql(j,db,"COMMIT");check(out.size()==4);
  sql(j,db,"BEGIN");var threadFailure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
  var thread=new Thread(()->{try{check(!j.active(db));sql(j,db,"BEGIN");j.add(db,32,()->out.add("thread"));sql(j,db,"COMMIT");}catch(Throwable failure){threadFailure.set(failure);}});
  thread.start();thread.join();if(threadFailure.get()!=null)throw new AssertionError(threadFailure.get());check(j.active(db));sql(j,db,"ROLLBACK");
  check(PaymentSqlTransactions.parse("-- comment\n rollback transaction to savepoint [a b];").name().equals("a b"));
  check(PaymentSqlTransactions.parse("BEGIN; SELECT 1").kind()==PaymentSqlTransactions.Kind.UNSUPPORTED);
  check(PaymentSqlTransactions.parse("BEGINNER").kind()==PaymentSqlTransactions.Kind.OTHER);
  check(PaymentSqlTransactions.parse("/*"+"x".repeat(100000)+"*/ BEGIN").kind()==PaymentSqlTransactions.Kind.UNSUPPORTED);
  check(PaymentSqlTransactions.parse("\"BEGIN\"").kind()==PaymentSqlTransactions.Kind.OTHER);
  check(PaymentSqlTransactions.parse("COMMIT"+" ".repeat(4097)).kind()==PaymentSqlTransactions.Kind.UNSUPPORTED);
  sql(j,db,"BEGIN");for(int i=0;i<256;i++)check(j.add(db,1,()->{}));
  try{j.add(db,1,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  j.close();j.close();check(!j.active(db));
  var identity=new PaymentSqlTransactions();sql(identity,db,"BEGIN");identity.verifyConnection(db,10);identity.add(db,1,()->{throw new AssertionError();});
  try{identity.verifyConnection(db,11);throw new AssertionError();}catch(IllegalStateException expected){}check(!identity.active(db));identity.close();
  var racing=new PaymentSqlTransactions();var entered=new java.util.concurrent.CountDownLatch(1);var leave=new java.util.concurrent.CountDownLatch(1);
  var raceFailure=new java.util.concurrent.atomic.AtomicReference<Throwable>();var late=new java.util.concurrent.atomic.AtomicInteger();
  var deliveryThread=new Thread(()->{try{sql(racing,db,"BEGIN");racing.add(db,1,()->{entered.countDown();try{leave.await();}catch(InterruptedException failure){throw new AssertionError(failure);}});racing.add(db,1,late::incrementAndGet);sql(racing,db,"COMMIT");}catch(Throwable failure){raceFailure.set(failure);}});
  deliveryThread.start();check(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));racing.close();leave.countDown();deliveryThread.join(5000);check(!deliveryThread.isAlive()&&raceFailure.get()==null&&late.get()==0);racing.close();
  var keyword=new PaymentSqlTransactions();
  sql(keyword,db,"SAVEPOINT 'SAVEPOINT'");sql(keyword,db,"ROLLBACK TO 'SAVEPOINT'");
  sql(keyword,db,"RELEASE 'SAVEPOINT'");check(!keyword.active(db));keyword.close();
  var unicode=new PaymentSqlTransactions();List<String> unicodeOut=new ArrayList<>();
  sql(unicode,db,"SAVEPOINT Ä");unicode.add(db,1,()->unicodeOut.add("keep"));
  sql(unicode,db,"SAVEPOINT ä");unicode.add(db,1,()->unicodeOut.add("drop"));
  sql(unicode,db,"ROLLBACK TO Ä");sql(unicode,db,"RELEASE Ä");
  check(unicodeOut.isEmpty()&&!unicode.active(db));unicode.close();
  // Global reservations must be reusable after close and after throwing delivery.
  for(int n=0;n<20;n++){var next=new PaymentSqlTransactions();sql(next,db,"BEGIN");for(int i=0;i<256;i++)next.add(db,1,()->{});next.close();}
  var fail=new PaymentSqlTransactions();sql(fail,db,"BEGIN");fail.add(db,1,()->{throw new IllegalStateException();});fail.add(db,1,()->out.add("after-failure"));
  try{sql(fail,db,"COMMIT");throw new AssertionError();}catch(IllegalStateException expected){}check(out.contains("after-failure"));fail.close();
  System.out.println("PASS: SQL journal commit/rollback, nested savepoint/release/rollback-to, implicit outer savepoint commit, thread isolation, bounded parser, capacity release, callback failure isolation and close; no host observer acceptance");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-sql-journal-') as tmp:
 p=Path(tmp)/'SqlChecks.java';p.write_text(program)
 sources=[root/'core/src/main/java/com/nice/mm/core/lifecycle/StateCapacity.java',root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentSqlTransactions.java',root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentTransactionCapacity.java',p]
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'SqlChecks'],check=True,timeout=20)
connection=sqlite3.connect(':memory:',isolation_level=None)
connection.execute('create table t(v text)')
for sql in ['BEGIN IMMEDIATE','insert into t values (\'a\')','SAVEPOINT x','insert into t values (\'b\')','SAVEPOINT y','insert into t values (\'c\')','ROLLBACK TO X','insert into t values (\'d\')','RELEASE x','END']:
 connection.execute(sql)
assert connection.execute('select v from t').fetchall()==[('a',),('d',)]
connection.close()
print('PASS: nested rollback-to/release expected delivery cross-checked with real SQLite in-memory transaction')
