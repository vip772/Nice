package android.app;
/** Test-only application binding map; no Android binder behavior is claimed. */
public class Application extends Service {
 public static String getProcessName(){return "com.tencent.mm";}
 public interface ActivityLifecycleCallbacks {
  void onActivityCreated(Activity activity, android.os.Bundle state);
  void onActivityStarted(Activity activity);
  void onActivityResumed(Activity activity);
  void onActivityPaused(Activity activity);
  void onActivityStopped(Activity activity);
  void onActivitySaveInstanceState(Activity activity, android.os.Bundle state);
  void onActivityDestroyed(Activity activity);
 }
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){}
 public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback){}
}
