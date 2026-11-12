package android.os;
import java.util.*;
public class Handler {
 public interface Callback{boolean handleMessage(Message message);}
 private final Callback callback;private final Map<Runnable,Long> timers=new IdentityHashMap<>();
 public Handler(Looper ignored){callback=null;}public Handler(Looper ignored,Callback callback){this.callback=callback;}
 private record Post(Handler owner,Runnable action){}
 private static final java.util.ArrayDeque<Post> POSTS=new java.util.ArrayDeque<>();
 public static boolean deferPosts,rejectPosts;
 public boolean post(Runnable work){if(rejectPosts)return false;if(deferPosts){synchronized(POSTS){POSTS.add(new Post(this,work));}}else work.run();return true;}
 public static int queuedPosts(){synchronized(POSTS){return POSTS.size();}}
 public static void drainPosts(){while(true){Post post;synchronized(POSTS){post=POSTS.poll();}if(post==null)return;post.action.run();}}
 public synchronized boolean postDelayed(Runnable work,long delay){timers.put(work,delay);return true;}
 public synchronized void removeCallbacks(Runnable work){timers.remove(work);}
 public synchronized void removeCallbacksAndMessages(Object ignored){timers.clear();}
 public void dispatch(Message message){if(callback!=null)callback.handleMessage(message);}
 public synchronized int timers(){return timers.size();}
 public void expire(){List<Runnable> work; synchronized(this){work=new ArrayList<>(timers.keySet());timers.clear();}work.forEach(Runnable::run);}
}
