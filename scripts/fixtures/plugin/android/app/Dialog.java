package android.app;
/** Local lifecycle recorder; no Android window or rendering behavior. */
public class Dialog implements android.content.DialogInterface {
 private android.content.DialogInterface.OnDismissListener listener;
 public boolean dismissed;public int shows,dismisses;public boolean failDismiss;
 public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener){this.listener=listener;}
 public void dismiss(){dismisses++;if(failDismiss)throw new IllegalStateException("dismiss fault");dismissed=true;if(listener!=null)listener.onDismiss(this);}
 public void show(){shows++;}public android.view.Window getWindow(){return null;}
}
