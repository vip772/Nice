"""Owned result SQL/production reader checks; SQLite/ART/FileObserver device behavior remains untested."""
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
                         'traceMsgid TEXT,direction INTEGER,type INTEGER,cardWrapListData BLOB)')
        database.execute('CREATE INDEX chatbot_message_idx_dialogueId ON chatbot_message(dialogueId)')
        rows = [(1, 8, 7, 'owned', 0, 1, b'old'), (2, 9, 7, 'owned', 0, 1, b'new'),
                (3, 10, 70, 'owned', 0, 1, b'other-query'), (4, 11, 7, 'foreign', 0, 1, b'other-trace'),
                (5, 12, 7, 'owned', 1, 1, b'uplink'), (6, 13, 7, 'owned', 0, 17, b'progress')]
        database.executemany('INSERT INTO chatbot_message VALUES(?,?,?,?,?,?,?)', rows)
        assert database.execute(sql, (7, 'owned')).fetchall() == [(9, 3, b'new')]
        plan = database.execute('EXPLAIN QUERY PLAN ' + sql, (7, 'owned')).fetchall()
        assert any('SEARCH' in row[3] and 'idx_dialogueId' in row[3] for row in plan), plan
        database.execute('INSERT INTO chatbot_message VALUES(7,14,7,?,0,1,?)', ('owned', b'x' * 70_000))
        answer, size, blob = database.execute(sql, (7, 'owned')).fetchone()
        assert answer == 14 and size == 70_000 and len(blob) == 65_537
    print('PASS actual SQLite SQL: indexed owned-query/trace/direction/type selection and preallocation blob bound', flush=True)
    fixtures = {
        'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {boolean moveToFirst();long getLong(int column);byte[] getBlob(int column);void close();}''',
        'android/database/sqlite/SQLiteDatabase.java': '''package android.database.sqlite;
import android.database.Cursor;
public final class SQLiteDatabase {
 public static final int OPEN_READONLY=1,NO_LOCALIZED_COLLATORS=16;
 public static byte[] data;public static long answer=9;public static int reads,closes,cursors,opens;
 public static boolean closeFailure,readFailure;public static Runnable onRead;public boolean closed;
 public static SQLiteDatabase openDatabase(String p,Object factory,int flags){if(flags!=17||!p.endsWith("/ChatBot/chatbot_message.sqlite3"))throw new AssertionError();opens++;return new SQLiteDatabase();}
 // API 36 can reopen a connection on first prepare. LruCache then needs a positive capacity.
 private int statementCapacity=25;
 public void setMaxSqlCacheSize(int n){statementCapacity=n;}
 public Cursor rawQuery(String sql,String[] args){
  if(statementCapacity<=0)throw new IllegalArgumentException("maxSize <= 0");
  if(!sql.contains("direction=0 AND type=1")||!sql.contains("substr(cardWrapListData,1,65537)")||!args[0].equals("7")||!args[1].equals("owned"))throw new AssertionError();
  reads++;if(onRead!=null){Runnable action=onRead;onRead=null;action.run();}if(readFailure)throw new IllegalStateException("fixture read");
  return new Cursor(){public boolean moveToFirst(){return data!=null;}
   public long getLong(int column){return column==0?answer:data.length;}
   public byte[] getBlob(int column){if(column!=2)throw new AssertionError();return java.util.Arrays.copyOf(data,Math.min(data.length,65537));}
   public void close(){cursors++;}};
 }
 public void close(){if(closeFailure){closeFailure=false;throw new IllegalStateException("fixture close");}if(closed)throw new AssertionError("double close");closed=true;closes++;}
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
