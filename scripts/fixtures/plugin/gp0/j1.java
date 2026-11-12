package gp0;
public class j1 {public static final Storage STORE=new Storage();public static Storage x(){return STORE;}
 public static final com.tencent.mm.modelbase.r1 QUEUE=new com.tencent.mm.modelbase.r1();
 public static Runnable afterQueue;public static boolean queueAvailable=true;
 public static com.tencent.mm.modelbase.r1 e(){if(afterQueue!=null)afterQueue.run();return queueAvailable?QUEUE:null;}
 public static class Storage {public Database f=new Database();}
 public static class Database {
  public int closes,writes;public boolean change;public java.util.List<Object[]> rows=java.util.List.<Object[]>of(new Object[]{1L,"row"});
  public android.database.Cursor B(String sql,String[] args){
   java.util.List<Object[]> result=sql.contains("userinfo")?java.util.List.<Object[]>of(new Object[]{"account"}):rows;
   String[] columns=sql.contains("userinfo")?new String[]{"value"}:new String[]{"id","body"};
   final int[] pos={-1};return (android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{android.database.Cursor.class},(p,m,a)->{
    int col=a!=null&&a.length>0&&a[0] instanceof Integer?(Integer)a[0]:0;
    return switch(m.getName()) {
     case "moveToFirst" -> {pos[0]=0;yield !result.isEmpty();}
     case "moveToNext" -> {pos[0]++;yield pos[0]<result.size();}
     case "getColumnNames" -> columns;
     case "isNull" -> result.get(pos[0])[col]==null;
     case "getType" -> result.get(pos[0])[col]==null?0:result.get(pos[0])[col] instanceof Number?1:3;
     case "getLong" -> ((Number)result.get(pos[0])[col]).longValue();
     case "getString" -> (String)result.get(pos[0])[col];
     case "close" -> {closes++;if(change){change=false;STORE.f=new Database();}yield null;}
     default -> throw new UnsupportedOperationException(m.getName());
    };});
  }
 }
}
