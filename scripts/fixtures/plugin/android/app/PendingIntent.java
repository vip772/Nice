package android.app;
public final class PendingIntent {
 public static final int FLAG_CANCEL_CURRENT=1,FLAG_IMMUTABLE=2,FLAG_ONE_SHOT=4,FLAG_UPDATE_CURRENT=8;
 public static volatile java.util.function.Consumer<PendingIntent> onCreated;
 public final android.content.Intent intent;
 public final java.util.concurrent.CountDownLatch cancelled=new java.util.concurrent.CountDownLatch(1);
 public final int code, flags;
 private PendingIntent(android.content.Intent intent,int code,int flags){this.intent=intent;this.code=code;this.flags=flags;}
 public static PendingIntent getActivities(android.content.Context c,int code,android.content.Intent[] intents,int flags){
  if(intents.length!=1)throw new AssertionError("Expected one activity intent");
  return getActivity(c,code,intents[0],flags,null);
 }
 public void cancel(){cancelled.countDown();}
 public static PendingIntent getActivity(android.content.Context c,int code,android.content.Intent i,int flags,android.os.Bundle options){
  PendingIntent pending=new PendingIntent(i,code,flags);
  var callback=onCreated;
  if(callback!=null)callback.accept(pending);
  return pending;
 }
}
