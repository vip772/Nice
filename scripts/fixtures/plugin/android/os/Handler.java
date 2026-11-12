package android.os;
import java.util.*;
public class Handler {
 public interface Callback{boolean handleMessage(Message message);}
 private final Callback callback;private final Map<Runnable,Long> timers=new IdentityHashMap<>();
 public Handler(Looper ignored){callback=null;}public Handler(Looper ignored,Callback callback){this.callback=callback;}
 public boolean post(Runnable work){work.run();return true;}
 public synchronized boolean postDelayed(Runnable work,long delay){timers.put(work,delay);return true;}
 public synchronized void removeCallbacks(Runnable work){timers.remove(work);}
 public synchronized void removeCallbacksAndMessages(Object ignored){timers.clear();}
 public void dispatch(Message message){if(callback!=null)callback.handleMessage(message);}
 public synchronized int timers(){return timers.size();}
 public void expire(){List<Runnable> work; synchronized(this){work=new ArrayList<>(timers.keySet());timers.clear();}work.forEach(Runnable::run);}
}
