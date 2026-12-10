package android.os;
import java.util.*;
public class Handler {
 public interface Callback{boolean handleMessage(Message message);}
 private final Callback callback;private final Map<Runnable,Long> timers=new LinkedHashMap<>();
 public Handler(Looper ignored){callback=null;}public Handler(Looper ignored,Callback callback){this.callback=callback;}
 private record Post(Handler owner,Runnable action){}
 private static final java.util.ArrayDeque<Post> POSTS=new java.util.ArrayDeque<>();
 public static volatile boolean deferPosts,rejectPosts,rejectTimers;
 public boolean post(Runnable work){if(rejectPosts)return false;if(deferPosts){synchronized(POSTS){POSTS.add(new Post(this,work));}}else work.run();return true;}
 public static int queuedPosts(){synchronized(POSTS){return POSTS.size();}}
 public static Runnable takeNextPost(){synchronized(POSTS){Post post=POSTS.poll();return post==null?null:post.action;}}
 public static void drainPosts(){Runnable post;while((post=takeNextPost())!=null)post.run();}
 public synchronized boolean postDelayed(Runnable work,long delay){if(rejectTimers)return false;timers.put(work,delay);return true;}
 public synchronized void removeCallbacks(Runnable work){timers.remove(work);synchronized(POSTS){POSTS.removeIf(p->p.owner==this&&p.action==work);}}
 public synchronized void removeCallbacksAndMessages(Object ignored){timers.clear();synchronized(POSTS){POSTS.removeIf(p->p.owner==this);}}
 public void dispatch(Message message){if(callback!=null)callback.handleMessage(message);}
 public synchronized int timers(){return timers.size();}
 public void expire(){expireThrough(Long.MAX_VALUE);}
 public void expireThrough(long delay){List<Runnable> work=new ArrayList<>();synchronized(this){
  var entries=timers.entrySet().iterator();while(entries.hasNext()){var entry=entries.next();if(entry.getValue()<=delay){work.add(entry.getKey());entries.remove();}}
 }work.forEach(Runnable::run);}
}
