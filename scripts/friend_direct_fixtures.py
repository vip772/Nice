"""Explicit Android/3180 boundaries for current friend-direct production regression.

No com.nice production class is substituted. SQL filtering has its separate real
SQLite suite; this boundary controls timing, cancellation, UI failures and paging.
"""


def extend(fixtures):
    f = dict(fixtures)

    def add(name, text):
        source = f[name]
        at = source.rfind('}')
        f[name] = source[:at] + text + source[at:]

    add('android/util/DisplayMetrics.java', 'public int heightPixels=1920;')
    add('android/view/View.java', '''
 public boolean enabled=true,pressed;public boolean isEnabled(){return enabled;}public void setEnabled(boolean value){enabled=value;}
 public boolean isPressed(){return pressed;}public void setPressed(boolean value){pressed=value;}
 public boolean performClick(){if(mListenerInfo.mOnClickListener!=null){mListenerInfo.mOnClickListener.onClick(this);return true;}return false;}
 public void bringToFront(){if(getParent() instanceof ViewGroup group)group.bringChildToFront(this);}
 public void setOverScrollMode(int mode){}
''')
    add('android/view/ViewGroup.java', 'public void bringChildToFront(View view){if(children.remove(view))children.add(view);}')
    f['android/view/MotionEvent.java'] = '''package android.view;public final class MotionEvent {
 public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_OUTSIDE=4,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
 private final int action;private final int[] ids;private final float[] xs,ys;
 public MotionEvent(int action,int[] ids,float[] xs,float[] ys){this.action=action;this.ids=ids;this.xs=xs;this.ys=ys;}
 public static MotionEvent point(int action,float x,float y){return new MotionEvent(action,new int[]{7},new float[]{x},new float[]{y});}
 public int getActionMasked(){return action;}public int getAction(){return action;}public int getPointerCount(){return ids.length;}
 public float getX(){return xs[0];}public float getY(){return ys[0];}public float getX(int index){return xs[index];}public float getY(int index){return ys[index];}
 public int getPointerId(int index){return ids[index];}public int findPointerIndex(int id){for(int i=0;i<ids.length;i++)if(ids[i]==id)return i;return -1;}
 public long getEventTime(){return 0;}public long getDownTime(){return 0;}public void setAction(int value){}public void recycle(){}
}'''
    f['android/view/ViewConfiguration.java'] = '''package android.view;public class ViewConfiguration {public static ViewConfiguration get(android.content.Context c){return new ViewConfiguration();}public int getScaledTouchSlop(){return 8;}public static int getLongPressTimeout(){return 500;}}'''
    f['android/content/DialogInterface.java'] = '''package android.content;public interface DialogInterface {void cancel();void dismiss();interface OnShowListener {void onShow(DialogInterface dialog);}interface OnDismissListener {void onDismiss(DialogInterface dialog);}interface OnClickListener {void onClick(DialogInterface dialog,int which);}}'''
    f['android/app/Dialog.java'] = '''package android.app;public class Dialog implements android.content.DialogInterface {
 public static boolean failShow,failDismiss;public static int shows,dismisses;public static Dialog latest;
 public android.view.View content;private boolean showing;private android.content.DialogInterface.OnDismissListener dismissed;
 private final android.view.Window window=new android.view.Window();
 public Dialog(){this(new Activity());}public Dialog(android.content.Context context){window.decor=new android.widget.FrameLayout(context);}
 public void setContentView(android.view.View view){content=view;}public android.view.Window getWindow(){return window;}
 public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener){dismissed=listener;}
 public boolean isShowing(){return showing;}public void show(){if(failShow)throw new IllegalStateException("native show fixture");shows++;latest=this;showing=true;}
 public void dismiss(){if(failDismiss)throw new IllegalStateException("native dismiss fixture");boolean was=showing;showing=false;dismisses++;if(was&&dismissed!=null)dismissed.onDismiss(this);}
 public void cancel(){dismiss();}
}'''
    add('android/view/Window.java', '''
 private WindowManager.LayoutParams attributes=new WindowManager.LayoutParams();
 public WindowManager.LayoutParams getAttributes(){return attributes;}public void setAttributes(WindowManager.LayoutParams value){attributes=value;}
''')
    # Keep inherited window flags while adding the standard dialog attributes.
    source = f.get('android/view/WindowManager.java',
                   'package android.view;public interface WindowManager {public static class LayoutParams {public int flags;public static final int FLAG_TRANSLUCENT_STATUS=0x04000000,FLAG_TRANSLUCENT_NAVIGATION=0x08000000;}}')
    source = source.replace('public static class LayoutParams {', '''public static class LayoutParams {
 public int gravity,x,y,width,height,windowAnimations,softInputMode;
 public static final int SOFT_INPUT_ADJUST_RESIZE=16,SOFT_INPUT_STATE_ALWAYS_HIDDEN=3;
''')
    f['android/view/WindowManager.java'] = source
    add('android/widget/BaseAdapter.java', '''
 public int getCount(){return 0;}public Object getItem(int p){return null;}public long getItemId(int p){return p;}
 public boolean isEnabled(int p){return true;}public android.view.View getView(int p,android.view.View v,android.view.ViewGroup parent){return v;}
''')
    add('android/widget/AdapterView.java', '''
 public interface OnItemClickListener {void onItemClick(AdapterView<?> parent,android.view.View row,int position,long id);}
 private OnItemClickListener click;public void setOnItemClickListener(OnItemClickListener value){click=value;}
 public boolean performItemClick(android.view.View row,int position,long id){if(click==null)return false;click.onItemClick(this,row,position,id);return true;}
''')
    add('android/widget/ListView.java', 'public android.graphics.drawable.Drawable divider;public int dividerHeight;public void setDivider(android.graphics.drawable.Drawable value){divider=value;}public void setDividerHeight(int height){dividerHeight=height;}')
    add('android/widget/ImageView.java', '''
 public boolean failImageWrite;public android.graphics.Bitmap bitmap;
''')
    f['android/widget/ImageView.java'] = f['android/widget/ImageView.java'].replace(
        'public void setImageDrawable(android.graphics.drawable.Drawable value){drawable=value;}',
        'public void setImageDrawable(android.graphics.drawable.Drawable value){if(failImageWrite)throw new IllegalStateException("image write fixture");bitmap=null;drawable=value;}').replace(
        'public void setImageBitmap(android.graphics.Bitmap value){}',
        'public void setImageBitmap(android.graphics.Bitmap value){if(failImageWrite)throw new IllegalStateException("image write fixture");bitmap=value;}')
    add('android/graphics/Bitmap.java', '''
 public enum Config {ARGB_8888}public int allocation;public int getAllocationByteCount(){return allocation>0?allocation:getByteCount();}
''')
    f['android/graphics/BitmapFactory.java'] = '''package android.graphics;public class BitmapFactory {
 public static int width=192,height=192,allocation;public static Bitmap last;public static int decodes;
 public static class Options {public boolean inJustDecodeBounds,inScaled;public int outWidth,outHeight,inSampleSize=1;public Bitmap.Config inPreferredConfig;}
 public static Bitmap decodeByteArray(byte[] data,int start,int length,Options options){if(options.inJustDecodeBounds){options.outWidth=width;options.outHeight=height;return null;}decodes++;last=new Bitmap((width+options.inSampleSize-1)/options.inSampleSize,(height+options.inSampleSize-1)/options.inSampleSize,0);last.allocation=allocation;return last;}
 public static Bitmap decodeFile(String path){return null;}
}'''
    f['android/graphics/drawable/RippleDrawable.java'] = '''package android.graphics.drawable;public class RippleDrawable extends Drawable {public final android.content.res.ColorStateList color;public final Drawable content,mask;public RippleDrawable(android.content.res.ColorStateList color,Drawable content,Drawable mask){this.color=color;this.content=content;this.mask=mask;}}'''
    f['android/graphics/drawable/GradientDrawable.java'] = '''package android.graphics.drawable;
public class GradientDrawable extends Drawable {
 public static final int RECTANGLE=0,OVAL=1;public int shape=RECTANGLE,strokeWidth,strokeColor,color;public float cornerRadius;
 public void setShape(int value){shape=value;}public void setStroke(int width,int value){strokeWidth=width;strokeColor=value;}
 public void setCornerRadius(float value){cornerRadius=value;}public void setColor(int value){color=value;}
 public android.content.res.ColorStateList getColor(){return android.content.res.ColorStateList.valueOf(color);}
}'''
    f['android/content/ComponentName.java'] = '''package android.content;public class ComponentName {private final String pkg,name;public ComponentName(String pkg,String name){this.pkg=pkg;this.name=name;}public String getClassName(){return name;}public String getPackageName(){return pkg;}}'''
    add('android/content/Intent.java', 'public Intent setComponent(ComponentName value){className=value.getClassName();return this;}')
    add('android/app/Activity.java', '''
 public final java.util.List<android.content.Intent> startedActivities=new java.util.ArrayList<>();
 @Override public void startActivity(android.content.Intent intent){startedActivities.add(intent);}
''')
    # The production query remains untouched. Only deterministic returned rows/timing
    # are supplied here, because its independent suite executes its SQL on real SQLite.
    source = f['gp0/j1.java']
    source = source.replace('public android.database.Cursor B(', '''
 public static volatile int friendTotal=75;public static volatile boolean unavailableCount,nullPage;
 public static volatile String avatarUrl="";public static volatile java.util.concurrent.CountDownLatch avatarEntered,avatarRelease;
 public static final java.util.concurrent.atomic.AtomicInteger friendQueries=new java.util.concurrent.atomic.AtomicInteger();
 public android.database.Cursor B(''')
    source = source.replace('if(!sql.startsWith("SELECT "))', 'if(!sql.startsWith("SELECT ")&&!sql.startsWith("WITH target "))')
    source = source.replace('if(sql.contains("FROM chatroom"))rows.add', '''if(sql.startsWith("WITH target ")){
  friendQueries.incrementAndGet();
  if(sql.contains("COUNT(*)"))rows.add(new Object[]{unavailableCount?-1:friendTotal});
  else {if(nullPage)return null;int offset=Integer.parseInt(args[2]);for(int i=offset;i<Math.min(friendTotal,offset+33);i++)rows.add(new Object[]{(args[0].startsWith("two")?"two":"friend")+String.format("%03d",i),"昵称"+i});}
 }
 else if(sql.contains("FROM img_flag")) {
  if(sql.startsWith("SELECT username,")) for(String id:args)rows.add(new Object[]{id,avatarUrl});
  else rows.add(new Object[]{avatarUrl});
 }
 else if(sql.contains("FROM chatroom"))rows.add''')
    source = source.replace('java.util.List<Object[]> rows=new java.util.ArrayList<>();', '''
 if(sql.contains("FROM img_flag")){var signal=avatarEntered;var gate=avatarRelease;if(signal!=null){avatarEntered=null;signal.countDown();if(gate!=null){boolean interrupted=false;for(;;)try{gate.await();break;}catch(InterruptedException error){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}}}
 java.util.List<Object[]> rows=new java.util.ArrayList<>();''')
    f['gp0/j1.java'] = source
    return f
