package android.database.sqlite;
import android.content.Context;
import android.database.Cursor;
import java.io.File;
public abstract class SQLiteOpenHelper {
 private final Context context;private final String name;private final int version;private SQLiteDatabase database;
 public SQLiteOpenHelper(Context c,String n,Object factory,int v){context=c;name=n;version=v;}
 public synchronized SQLiteDatabase getWritableDatabase(){if(database!=null)return database;File file=context.getDatabasePath(name);database=new SQLiteDatabase(file);onConfigure(database);int old;try(Cursor cursor=database.rawQuery("PRAGMA user_version",null)){cursor.moveToFirst();old=cursor.getInt(0);}if(old==0){onCreate(database);database.execSQL("PRAGMA user_version="+version);}else if(old<version){onUpgrade(database,old,version);database.execSQL("PRAGMA user_version="+version);}else if(old>version)throw new IllegalStateException("Database downgrade");return database;}
 public synchronized void close(){if(database!=null){database.close();database=null;}}
 public void onConfigure(SQLiteDatabase database){} public abstract void onCreate(SQLiteDatabase database);public abstract void onUpgrade(SQLiteDatabase database,int oldVersion,int newVersion);
}