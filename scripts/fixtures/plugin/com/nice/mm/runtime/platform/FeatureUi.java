package com.nice.mm.runtime.platform;
import com.nice.mm.core.feature.FeatureContext;
/** Explicit main-queue/notice double for the real host lifecycle. */
public final class FeatureUi implements AutoCloseable {
 public static FeatureUi open(FeatureContext feature,android.app.Application application)throws Exception {
  FeatureUi ui=new FeatureUi();feature.own(ui);return ui;
 }
 private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
 public boolean post(Runnable action){return main.post(action);}
 public static android.app.Activity testResumed;
 public android.app.Activity activity(){return testResumed;}
 public void notice(String text){} public void close(){testResumed=null;main.removeCallbacksAndMessages(null);}
}