"""Owned result SQL/production reader checks; in-memory SQLite and WCDB interface doubles."""
import argparse
from pathlib import Path
import re
import sqlite3
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def run(work: Path):
    work.mkdir(parents=True, exist_ok=False)
    source = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiStore.java'
    declaration = source.read_text().split('private static final String SQL = ', 1)[1].split(';', 1)[0]
    sql = ''.join(re.findall(r'"([^"]*)"', declaration))
    with sqlite3.connect(':memory:') as database:
        database.execute('CREATE TABLE chatbot_message(localId INTEGER PRIMARY KEY,svrid INTEGER,dialogueId INTEGER,'
                         'traceMsgid TEXT,direction INTEGER,type INTEGER,cardWrapListData BLOB,userQaSeq INTEGER DEFAULT 0)')
        database.execute('CREATE INDEX chatbot_message_idx_dialogueId ON chatbot_message(dialogueId)')
        rows = [(1, 8, 7, 'owned', 0, 1, b'old'), (2, 9, 7, 'owned', 0, 1, b'new'),
                (3, 10, 70, 'owned', 0, 1, b'other-query'), (4, 11, 7, 'foreign', 0, 1, b'other-trace'),
                (5, 12, 7, 'owned', 1, 1, b'uplink'), (6, 13, 7, 'owned', 0, 17, b'progress')]
        database.executemany('INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(?,?,?,?,?,?,?)', rows)
        assert database.execute(sql, (7, 'owned')).fetchall() == [(9, 3, b'new')]
        database.executemany('INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(?,?,?,?,?,?,?)', [
            (8, 15, 7, 'owned', 0, 30, b'partial'), (9, 15, 7, 'owned', 0, 30, b'complete'),
            (10, 16, 7, 'other', 0, 30, b'wrong'), (11, 17, 7, 'owned', 1, 30, b'echo')])
        assert database.execute(sql, (7, 'owned')).fetchall() == [(9, 3, b'new'), (15, 8, b'complete')]
        uplink = source.read_text().split('private static final String UPLINK = ', 1)[1].split(';', 1)[0]
        uplink = ''.join(re.findall(r'"([^"]*)"', uplink))
        token = '[请求编号 test-1]'
        def matches():
            return database.execute(uplink, (11, token)).fetchall()
        database.execute('UPDATE chatbot_message SET cardWrapListData=? WHERE localId=11', (token.encode(),))
        assert not matches()
        database.executemany('INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(?,?,?,?,?,?,?)', [
            (12, 7, 7, 'owned', 1, 1, b'other'), (13, 20, 20, 'echo', 0, 1, token.encode())])
        assert not matches()
        database.execute("INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(14,7,7,'owned',1,1,?)", (b'prefix' + token.encode(),))
        assert matches() == [(7, 'owned', 0)]
        database.execute("INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(15,8,8,'other',1,1,?)", (token.encode(),))
        assert len(matches()) == 2
        # The same prompt and image can have different traces. One request number anchors both.
        picture = source.read_text().split('private static final String PICTURE_SQL = ', 1)[1].split(';', 1)[0]
        picture = ''.join(re.findall(r'"([^"]*)"', picture))
        def replies(seq=71):
            return database.execute(picture, (21, 20, 'prompt', seq, 21, seq, 20)).fetchall()
        def add(*row):
            database.execute('INSERT INTO chatbot_message VALUES(?,?,?,?,?,?,?,?)', row)
        add(16, 18, 21, 'stale-image', 1, 1, b'old', 71)
        add(17, 19, 21, 'prompt', 0, 1, b'old answer', 71)
        add(22, 21, 21, 'prompt', 1, 30, token.encode(), 71)
        assert database.execute(uplink, (20, token)).fetchall() == [(21, 'prompt', 71)]
        add(23, 32, 21, 'image', 0, 30, b'first', 71)
        add(24, 33, 21, 'stale-image', 0, 30, b'wrong', 71)
        add(25, 35, 21, 'image', 0, 30, b'wrong seq', 72)
        add(26, 36, 21, 'foreign', 0, 30, b'foreign trace', 71)
        add(27, 37, 22, 'image', 1, 1, b'foreign dialogue', 71)
        add(28, 38, 21, 'image', 1, 30, b'no image', 71)
        add(29, 39, 21, 'foreign', 1, 1, b'other round', 72)
        assert not replies()
        add(21, 20, 21, 'image', 1, 1, b'photo', 71)
        assert replies() == [(32, 5, b'first')] and not replies(0)
        add(30, 40, 21, 'prompt', 0, 30, b'text', 71)
        add(31, 41, 21, 'image', 0, 1, b'edit', 71)
        assert replies() == [(41, 4, b'edit'), (40, 4, b'text')]
        add(32, 42, 21, 'other-image', 1, 1, b'ambiguous', 71)
        assert replies() == [(40, 4, b'text')]
        assert database.execute(sql, (21, 'prompt')).fetchall() == [(19, 10, b'old answer'), (40, 4, b'text')]
        plan = database.execute('EXPLAIN QUERY PLAN ' + picture, (21, 20, 'prompt', 71, 21, 71, 20)).fetchall()
        assert sum('SEARCH' in row[3] and 'idx_dialogueId' in row[3] for row in plan) >= 2, plan
        print('PASS image and prompt replies, late sibling, no stale/foreign/ambiguous trace, indexed pair')
        plan = database.execute('EXPLAIN QUERY PLAN ' + sql, (7, 'owned')).fetchall()
        assert any('SEARCH' in row[3] and 'idx_dialogueId' in row[3] for row in plan), plan
        database.execute('INSERT INTO chatbot_message(localId,svrid,dialogueId,traceMsgid,direction,type,cardWrapListData) VALUES(7,14,7,?,0,1,?)', ('owned', b'x' * 70_000))
        answer, size, blob = database.execute(sql, (7, 'owned')).fetchone()
        assert answer == 14 and size == 70_000 and len(blob) == 65_537
    print('PASS actual SQLite SQL: indexed owned-query/trace/direction/type selection and preallocation blob bound', flush=True)
    fixtures = {
        'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {boolean moveToFirst();boolean moveToNext();String getString(int column);long getLong(int column);byte[] getBlob(int column);void close();}''',
        'android/database/sqlite/SQLiteDatabase.java': '''package android.database.sqlite;
import android.database.Cursor;
public final class SQLiteDatabase implements AutoCloseable {
 public static final int OPEN_READONLY=1,NO_LOCALIZED_COLLATORS=16;
 public static int reads,closes;
 public static SQLiteDatabase openDatabase(String file,Object factory,int flags,java.util.function.Consumer<SQLiteDatabase> handler){
  if(flags!=17||handler==null||!file.endsWith("/ChatBot/chatbot_message.sqlite3"))throw new AssertionError();
  return new SQLiteDatabase();
 }
 public Cursor rawQuery(String sql,String[] args){
  if(!sql.equals("SELECT IFNULL(MAX(localId),0) FROM chatbot_message")||args!=null)throw new AssertionError();
  reads++;return new Cursor(){
   public boolean moveToFirst(){return true;}public boolean moveToNext(){return false;}
   public String getString(int i){throw new AssertionError();}public long getLong(int i){return 42;}
   public byte[] getBlob(int i){throw new AssertionError();}public void close(){}
  };
 }
 public void close(){closes++;}
}''',
        'com/tencent/wcdb/core/Database.java': '''package com.tencent.wcdb.core;
public final class Database {
 public static boolean opened=true;
 public Database(String path){if(!path.endsWith("/ChatBot/chatbot_message.sqlite3"))throw new AssertionError();}
 public boolean isOpened(){return opened;}
 public void close(){throw new AssertionError("borrowed pool closed");}
}''',
        'com/tencent/wcdb/compat/SQLiteDatabase.java': '''package com.tencent.wcdb.compat;
import android.database.Cursor;
public final class SQLiteDatabase {
 public static byte[] data;public static long answer=9,sequence=71;public static String markerTrace="owned";public static int reads,opens,closes,uplinks;
 public static boolean closeFailure,readFailure;public static Runnable onRead;
 public SQLiteDatabase(com.tencent.wcdb.core.Database db){}
 public Cursor rawQuery(String sql,Object[] args){
  boolean baseline=sql.startsWith("SELECT IFNULL"), uplink=sql.startsWith("SELECT DISTINCT");
  if(baseline){if(args.length!=0)throw new AssertionError();}
  else if(uplink){if(!args[0].equals(42L)||!args[1].equals("marker"))throw new AssertionError();}
  else {
   if(!sql.contains("direction=0 AND type IN (1,30)")||!sql.contains("substr(cardWrapListData,1,65537)")
    ||!args[0].equals(7L)||args.length==2&&!args[1].equals("owned"))throw new AssertionError();
   if(args.length!=2 && !java.util.Arrays.equals(args,new Object[]{7L,42L,"owned",sequence,7L,sequence,42L}))throw new AssertionError();
   reads++;if(onRead!=null){Runnable action=onRead;onRead=null;action.run();}
   if(readFailure)throw new IllegalStateException("fixture read");
  }
  opens++;
  return new Cursor(){boolean closed;
   public boolean moveToFirst(){return baseline||(uplink?uplinks>0:data!=null);}
   public boolean moveToNext(){return uplink&&uplinks>1;}
   public String getString(int i){if(!uplink||i!=1)throw new AssertionError();return markerTrace;}
   public long getLong(int i){return baseline?42:uplink?(i==2?sequence:7):i==0?answer:data.length;}
   public byte[] getBlob(int i){if(i!=2)throw new AssertionError();return java.util.Arrays.copyOf(data,Math.min(data.length,65537));}
   public void close(){if(closeFailure){closeFailure=false;throw new IllegalStateException("fixture close");}
    if(closed)throw new AssertionError("double close");closed=true;closes++;}};
 }
 public void close(){throw new AssertionError("host-owned reader closed");}
}''',
        'android/os/FileObserver.java': '''package android.os;
public abstract class FileObserver {
 public static final int MODIFY=2,CLOSE_WRITE=8,MOVED_TO=128,CREATE=256;
 public static FileObserver last;public static int watching;
 public FileObserver(String path,int events){last=this;}
 public void startWatching(){watching++;}public void stopWatching(){watching--;}
 public abstract void onEvent(int event,String path);
}''',
        'com/tencent/mm/vfs/t7.java': '''package com.tencent.mm.vfs;public class t7 {
public static String root;public static String b(String name){if(!name.equals("chatbot"))throw new AssertionError();return root;}}''',
        'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
public class FeatureContext {
 public boolean active=true;public boolean reject;public final java.util.ArrayDeque<Runnable> queue=new java.util.ArrayDeque<>();
 public boolean isActive(){return active;}
 public java.util.concurrent.Future<?> submit(Runnable work,Runnable exited){if(reject)throw new java.util.concurrent.RejectedExecutionException();
  queue.add(()->{try{if(active)work.run();}finally{exited.run();}});return java.util.concurrent.CompletableFuture.completedFuture(null);}
 public void flush(){while(!queue.isEmpty())queue.remove().run();}
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>(new com.nice.mm.core.lifecycle.ResourceBudget(65536,65536,1),"fixture",128);}
}''',
        'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public class HostEnvironment {public static void requireWorker(){}}''',
    }
    sources = []
    for name, text in fixtures.items():
        path = work / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    core = ROOT / 'core/src/main/java/com/nice/mm/core'
    sources += [source, core / 'host/HostReflection.java', core / 'xiaowei/QuoteXiaoweiCards.java',
                *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java', 'BudgetCache.java')),
                ROOT / 'scripts/fixtures/quote-xiaowei/QuoteStoreChecks.java']
    subprocess.run(['javac', '--release', '17', '-d', str(work / 'classes'), *map(str, sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(work / 'classes'),
                    'com.nice.mm.runtime.host.quotexiaowei.QuoteStoreChecks', str(work / 'files')], check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    run(parser.parse_args().work)
