package android.database.sqlite;
import android.content.ContentValues;import android.database.Cursor;import com.nice.mm.runtime.ChatRecordDb;import java.io.File;import java.util.*;
/** Original-journal persistence/quotas double; transaction and SQL correctness remain device acceptance. */
public class SQLiteDatabase implements java.io.Closeable {public interface CursorFactory {}
 public static final Map<String,String> originals=new LinkedHashMap<>();
 public static long extraCount,extraBytes;public static boolean failInsert;
 public static SQLiteDatabase openOrCreateDatabase(File f,SQLiteDatabase.CursorFactory c){return new SQLiteDatabase();}
 public long setMaximumSize(long n){return n;}public void execSQL(String sql){}public void beginTransaction(){}public void setTransactionSuccessful(){}public void endTransaction(){}public void close(){}
 public Cursor rawQuery(String sql,String[] a){List<Object[]> rows=new ArrayList<>();
  if(sql.startsWith("SELECT count"))rows.add(new Object[]{extraCount+originals.size(),extraBytes+originals.values().stream().mapToLong(s->s.length()*2L).sum()});
  else {String v=originals.get(a[0]+":"+a[1]);if(v!=null)rows.add(new Object[]{sql.startsWith("SELECT 1")?1:v});}
  return ChatRecordDb.cursor(rows);
 }
 public long insertOrThrow(String table,String n,ContentValues v){if(failInsert)throw new IllegalStateException("journal fixture");originals.putIfAbsent(v.getAsString("account")+":"+v.getAsLong("msgId"),v.getAsString("content"));return 1;}
 public long insertWithOnConflict(String t,String n,ContentValues v,int c){return 1;}
 public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}
 public int update(String t,ContentValues v,String w,String[] a){return 1;}
 public int delete(String t,String w,String[] a){return originals.remove(a[0]+":"+a[1])!=null?1:0;}
}
