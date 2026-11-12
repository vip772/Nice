package android.app;
public final class PendingIntent {
 public static final int FLAG_CANCEL_CURRENT=1,FLAG_IMMUTABLE=2,FLAG_ONE_SHOT=4;
 public static volatile java.util.function.Consumer<PendingIntent> onCreated;
 public final android.content.Intent intent;
 public final java.util.concurrent.CountDownLatch cancelled=new java.util.concurrent.CountDownLatch(1);
 private PendingIntent(android.content.Intent intent){this.intent=intent;}
 public void cancel(){cancelled.countDown();}
 public static PendingIntent getActivity(android.content.Context c,int code,android.content.Intent i,int flags,android.os.Bundle options){
  PendingIntent pending=new PendingIntent(i);
  var callback=onCreated;
  if(callback!=null)callback.accept(pending);
  return pending;
 }
}
