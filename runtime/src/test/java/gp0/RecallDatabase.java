package gp0;
import android.database.Cursor;
import java.lang.reflect.Proxy;
import java.util.*;
/** Explicit host database fixture; executes real RecallNotices query/insert logic. */
public final class RecallDatabase {
 public volatile String account = "one";
 public volatile long server = 91;
 public volatile int inserts;
 public volatile boolean hideNotices;
 public final Map<String,String> reserved = new HashMap<>();
 public synchronized void reset() { account="one"; server=91; inserts=0; hideNotices=false; reserved.clear(); }
 public synchronized void insert(com.tencent.mm.storage.e9 message) {
  inserts++; reserved.put(account+":"+message.field_talker, message.q ? message.field_reserved : null);
 }
 public synchronized Cursor B(String sql, String[] args) {
  Object[] row;
  if(sql.contains("FROM userinfo")) row=new Object[]{account};
  else if(sql.startsWith("SELECT createTime")) row=new Object[]{1000L,1,42L,server,1,"fixture"};
  else if(sql.startsWith("SELECT 1")) {
   String identity=reserved.get(account+":"+args[0]);
   boolean found=identity!=null && (identity.equals(args[1]) || (args.length==3 && identity.equals(args[2])));
   row=found && (!hideNotices || sql.contains("msgId=?")) ? new Object[]{1} : null;
  } else throw new AssertionError(sql);
  Object[] result=row;
  return (Cursor) Proxy.newProxyInstance(Cursor.class.getClassLoader(),new Class[]{Cursor.class},(proxy,method,values)->{
   return switch(method.getName()) {
    case "moveToFirst" -> result!=null; case "getString" -> String.valueOf(result[(Integer)values[0]]);
    case "getLong" -> ((Number)result[(Integer)values[0]]).longValue();
    case "getInt" -> ((Number)result[(Integer)values[0]]).intValue();
    case "close" -> null; default -> throw new AssertionError(method.getName());
   };
  });
 }
}
