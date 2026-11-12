package kh5;
public class z extends gp0.j1.Database {
 public final Native a=new Native();public static class Native {public int calls;public Runnable after;
 public void execSQL(String sql,Object[] args){calls++;if(after!=null)after.run();}}
}
