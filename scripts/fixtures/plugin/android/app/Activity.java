package android.app;
public class Activity extends android.content.Context {
 private android.content.Intent intent;
 public android.content.Intent getIntent(){return intent;}
 public void setIntent(android.content.Intent value){intent=value;}
 public boolean isDestroyed(){return false;}public boolean isFinishing(){return false;}
}
