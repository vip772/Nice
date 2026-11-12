package android.app;
public final class ActivityOptions {
 public static final int MODE_BACKGROUND_ACTIVITY_START_ALLOWED=1,MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS=3;
 public static ActivityOptions makeBasic(){return new ActivityOptions();}
 public void setPendingIntentCreatorBackgroundActivityStartMode(int mode){}
 public android.os.Bundle toBundle(){return new android.os.Bundle();}
}
