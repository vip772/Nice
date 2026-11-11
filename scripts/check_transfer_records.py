"""Execute the production transfer record adapter on JDBC SQLite with explicit Android API doubles.
The SQL, transactions, validation, epoch logic and totals are production code. Not Android/Binder.
Requires --sqlite-jar (Xerial JDBC); --slf4j-jar only when the selected driver needs it.
"""
from pathlib import Path
import argparse
import ast
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sqlite-jar', required=True, type=Path)
parser.add_argument('--slf4j-jar', type=Path)
args = parser.parse_args()
tree = ast.parse((root / 'scripts/check_logging.py').read_text())
logging_fixtures = next(ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign)
                       and any(isinstance(target, ast.Name) and target.id == 'fixtures' for target in node.targets))
fixtures = {key: value for key, value in logging_fixtures.items() if key in ('android/os/Looper.java', 'android/os/Bundle.java')}
fixtures.update({
    'android/content/Context.java': '''package android.content;
public class Context { public final String path;public Context(String path){this.path=path;}public Context getApplicationContext(){return this;} }''',
    'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {boolean moveToFirst();String getString(int column);long getLong(int column);void close();}''',
    'android/database/sqlite/SQLiteDatabase.java': '''package android.database.sqlite;
import java.sql.*;import android.database.Cursor;
public final class SQLiteDatabase implements AutoCloseable {
 private final Connection connection;private boolean successful;public static volatile boolean failUpdate;
 SQLiteDatabase(String path){try{connection=DriverManager.getConnection("jdbc:sqlite:"+path);try(var s=connection.createStatement()){s.execute("PRAGMA busy_timeout=10000");}}catch(SQLException e){throw new IllegalStateException(e);}}
 public void beginTransaction(){successful=false;execSQL("BEGIN IMMEDIATE");}
 public void setTransactionSuccessful(){successful=true;}
 public void endTransaction(){execSQL(successful?"COMMIT":"ROLLBACK");}
 public void execSQL(String sql){execSQL(sql,new Object[0]);}
 public void execSQL(String sql,Object[] args){
  if(failUpdate&&sql.startsWith("UPDATE transfer_state SET total_count"))throw new IllegalStateException("Injected after event insert");
  try(var statement=connection.prepareStatement(sql)){for(int i=0;i<args.length;i++)statement.setObject(i+1,args[i]);statement.execute();}catch(SQLException e){throw new IllegalStateException(e);}
 }
 public Cursor rawQuery(String sql,String[] args){try{
  var statement=connection.prepareStatement(sql);if(args!=null)for(int i=0;i<args.length;i++)statement.setString(i+1,args[i]);
  var result=statement.executeQuery();
  return new Cursor(){public boolean moveToFirst(){try{return result.next();}catch(SQLException e){throw new IllegalStateException(e);}}
   public String getString(int column){try{return result.getString(column+1);}catch(SQLException e){throw new IllegalStateException(e);}}
   public long getLong(int column){try{return result.getLong(column+1);}catch(SQLException e){throw new IllegalStateException(e);}}
   public void close(){try{result.close();statement.close();}catch(SQLException e){throw new IllegalStateException(e);}}};
 }catch(SQLException e){throw new IllegalStateException(e);}}
 public void close(){try{connection.close();}catch(SQLException e){throw new IllegalStateException(e);}}
}''',
    'android/database/sqlite/SQLiteOpenHelper.java': '''package android.database.sqlite;
public abstract class SQLiteOpenHelper implements AutoCloseable {
 private final android.content.Context context;private SQLiteDatabase database;
 protected SQLiteOpenHelper(android.content.Context context,String name,Object factory,int version){this.context=context;}
 public SQLiteDatabase getReadableDatabase(){return getWritableDatabase();}
 public SQLiteDatabase getWritableDatabase(){if(database==null){database=new SQLiteDatabase(context.path);onConfigure(database);boolean empty;try(var cursor=database.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='transfer_state'",null)){cursor.moveToFirst();empty=cursor.getLong(0)==0;}if(empty)onCreate(database);}return database;}
 public void onConfigure(SQLiteDatabase database){}public abstract void onCreate(SQLiteDatabase database);public abstract void onUpgrade(SQLiteDatabase database,int oldVersion,int newVersion);
 public void close(){if(database!=null)database.close();}
}''',
    'com/nice/mm/runtime/config/TransferRecordsChecks.java': '''package com.nice.mm.runtime.config;
import android.content.Context;import android.os.Bundle;import com.nice.mm.core.feature.PaymentStatistics;
import java.util.*;import java.util.concurrent.*;
public final class TransferRecordsChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static String id(String value){return PaymentStatistics.amountIdentity("transfer:"+value);}
 public static void main(String[] args)throws Exception {
  Context context=new Context(args[0]);String epoch;
  try(var store=new TransferRecordStore(context)) {
   epoch=store.snapshot().getString("epoch");check(epoch.length()==36);
   check(store.record(id("one"),125,epoch)==TransferRecordStore.Result.ADDED);
   check(store.record(id("one"),900,epoch)==TransferRecordStore.Result.DUPLICATE);
   check(store.snapshot().getLong("totalCount")==1&&store.snapshot().getLong("totalFen")==125);
   android.database.sqlite.SQLiteDatabase.failUpdate=true;
   try{store.record(id("rollback"),200,epoch);throw new AssertionError();}catch(IllegalStateException expected){}
   android.database.sqlite.SQLiteDatabase.failUpdate=false;
   check(store.snapshot().getLong("totalFen")==125);
   check(store.record(id("rollback"),200,epoch)==TransferRecordStore.Result.ADDED);
  }
  try(var store=new TransferRecordStore(context)) {
   check(store.record(id("one"),125,epoch)==TransferRecordStore.Result.DUPLICATE);
   check(store.snapshot().getLong("totalFen")==325);
  }
  var executor=Executors.newFixedThreadPool(8);
  try {
   var jobs=new ArrayList<Future<TransferRecordStore.Result>>();
   for(int i=0;i<24;i++)jobs.add(executor.submit(()->{try(var store=new TransferRecordStore(context)){return store.record(id("parallel"),77,epoch);}}));
   int added=0;for(var job:jobs)if(job.get(15,TimeUnit.SECONDS)==TransferRecordStore.Result.ADDED)added++;
   check(added==1);
  } finally {executor.shutdownNow();}
  try(var direct=new android.database.sqlite.SQLiteOpenHelper(context,"",null,1){public void onCreate(android.database.sqlite.SQLiteDatabase d){}public void onUpgrade(android.database.sqlite.SQLiteDatabase d,int a,int b){}}) {
   direct.getWritableDatabase().execSQL("UPDATE transfer_state SET day='2000-01-01',today_count=90,today_fen=9000");
  }
  try(var store=new TransferRecordStore(context)) {
   check(store.record(id("new-day"),250,epoch)==TransferRecordStore.Result.ADDED);
   Bundle data=store.snapshot();check(data.getLong("todayCount")==1&&data.getLong("todayFen")==250);
   check(data.getLong("totalCount")==4&&data.getLong("totalFen")==652);
   store.clear();data=store.snapshot();String next=data.getString("epoch");
   check(!next.equals(epoch)&&data.getLong("totalCount")==0&&data.getLong("totalFen")==0);
   check(store.record(id("late"),99,epoch)==TransferRecordStore.Result.STALE);
   check(store.record(id("after-clear"),500,next)==TransferRecordStore.Result.ADDED);
   check(store.snapshot().getLong("totalCount")==1&&store.snapshot().getLong("totalFen")==500);
   try{store.record("invalid",5,next);throw new AssertionError();}catch(IllegalArgumentException expected){}
   try{store.record(id("negative"),-1,next);throw new AssertionError();}catch(IllegalArgumentException expected){}
  }
  android.os.Looper.setMain(true);
  try{new TransferRecordStore(context);throw new AssertionError();}catch(RejectedExecutionException expected){}
  finally{android.os.Looper.setMain(false);}
  System.out.println("PASS production TransferRecordStore with real JDBC SQLite: success totals, lost-reply/reopen dedup, insert/update rollback, 24 concurrent duplicates, midnight rollover, atomic independent clear, stale receipt rejection, recording after clear, validation and main-thread rejection; Android database bridge is an explicit double");
 }
}'''
})
with tempfile.TemporaryDirectory(prefix='nice-transfer-records-') as temporary:
    work = Path(temporary)
    sources = list((root / 'core/src/main/java').rglob('*.java'))
    sources.append(root / 'runtime/src/main/java/com/nice/mm/runtime/config/TransferRecordStore.java')
    for name, text in fixtures.items():
        target = work / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        sources.append(target)
    dependencies = [work, args.sqlite_jar]
    if args.slf4j_jar:
        dependencies.append(args.slf4j_jar)
    cp = ':'.join(map(str, dependencies))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.config.TransferRecordsChecks', str(work / 'records.db')], check=True, timeout=45)
