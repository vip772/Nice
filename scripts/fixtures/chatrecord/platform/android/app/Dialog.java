package android.app;
public class Dialog implements android.content.DialogInterface {
 private boolean showing;private android.content.DialogInterface.OnDismissListener listener;
 private final android.view.Window window=new android.view.Window();
 public Dialog(){}public Dialog(android.content.Context context){}
 public void setContentView(android.view.View view){window.decor=view;}
 public android.view.Window getWindow(){return window;}
 public void setOnDismissListener(android.content.DialogInterface.OnDismissListener value){listener=value;}
 public void show(){showing=true;}public boolean isShowing(){return showing;}
 public void cancel(){dismiss();}public void dismiss(){boolean old=showing;showing=false;if(old&&listener!=null)listener.onDismiss(this);}
}
