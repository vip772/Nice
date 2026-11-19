"""Explicit Android/WeChat bodies for chat utility regressions; production stays real."""

def extend(fixtures):
    f = dict(fixtures)
    f['android/content/DialogInterface.java'] = f['android/content/DialogInterface.java'].replace('public interface DialogInterface {', 'public interface DialogInterface {public interface OnClickListener {void onClick(DialogInterface dialog,int which);}')
    f['android/content/Intent.java'] = f['android/content/Intent.java'].replace('public class Intent {', '''public class Intent {
 public boolean hasExtra(String key){return values.containsKey(key)||extras.containsKey(key);}
 public void removeExtra(String key){values.remove(key);extras.keySet().remove(key);}
''')
    f['com/tencent/mm/ui/chatting/component/cn.java'] = 'package com.tencent.mm.ui.chatting.component;public class cn {public void u0(int value){}}'
    f['com/tencent/mm/ui/transmit/SelectConversationUI.java'] = 'package com.tencent.mm.ui.transmit;public class SelectConversationUI extends android.app.Activity {public boolean s8(boolean value){return true;}}'
    f['com/tencent/mm/ui/mvvm/MvvmContactListUI.java'] = 'package com.tencent.mm.ui.mvvm;public class MvvmContactListUI extends android.app.Activity {public void onCreate(android.os.Bundle value){}}'
    f['ao5/o.java'] = 'package ao5;public class o {private android.content.Intent intent=new android.content.Intent();public android.content.Intent getIntent(){return intent;}}'
    f['of5/a.java'] = 'package of5;public class a {}'
    f['sr5/d5.java'] = 'package sr5;public class d5 extends ao5.o {public of5.a F7(){return new of5.a();}}'
    f['pq/b.java'] = '''package pq;public class b {
 public static boolean C(android.content.Context c){return true;}public static boolean D(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}
 public static boolean e(android.content.Context c){return true;}public static boolean f(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}
 public static boolean h(android.content.Context c,boolean x,android.content.DialogInterface.OnClickListener l){return true;}public static boolean i(android.content.Context c,boolean x,android.os.Bundle b){return true;}
 public static boolean v(android.content.Context c){return true;}public static boolean w(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}public static boolean H(){return true;}
}'''
    f['b41/c.java'] = 'package b41;public final class c extends RuntimeException {}'
    f['dm3/k0.java'] = '''package dm3;public class k0 {
 public static RuntimeException failure;
 public static z cj(){if(failure!=null)throw failure;return new z();}
}'''
    f['fm/g10.java'] = 'package fm;public class g10 {public boolean a=true,b=true,c=true;public String d="original";}'
    f['com/tencent/mm/autogen/events/VoipCheckIsDeviceUsingEvent.java'] = 'package com.tencent.mm.autogen.events;public class VoipCheckIsDeviceUsingEvent extends com.tencent.mm.sdk.event.IEvent {public final fm.g10 g=new fm.g10();}'
    f['com/tencent/mm/plugin/msgquote/model/MsgQuoteItem.java'] = 'package com.tencent.mm.plugin.msgquote.model;public class MsgQuoteItem {}'
    f['com/tencent/mm/ui/chatting/viewitems/nq.java'] = 'package com.tencent.mm.ui.chatting.viewitems;public class nq {public static boolean g(gk5.d page,com.tencent.mm.storage.e9 message,com.tencent.mm.plugin.msgquote.model.MsgQuoteItem quote){return true;}}'
    f['com/tencent/mm/ui/MMFragmentActivity.java'] = 'package com.tencent.mm.ui;public class MMFragmentActivity extends android.app.Activity {public boolean dispatchTouchEvent(android.view.MotionEvent e){return false;}}'
    f['com/tencent/mm/ui/LauncherUI.java'] = 'package com.tencent.mm.ui;public class LauncherUI extends MMFragmentActivity {}'
    f['com/tencent/mm/ui/LauncherUIBottomTabView.java'] = 'package com.tencent.mm.ui;public class LauncherUIBottomTabView extends android.view.ViewGroup {public LauncherUIBottomTabView(android.content.Context c){super(c);}}'
    f['com/tencent/mm/plugin/messenger/foundation/h2.java'] = f['com/tencent/mm/plugin/messenger/foundation/h2.java'].replace('implements tn3.c4 {', 'implements tn3.c4 {public com.tencent.mm.storage.l4 ej(){return new com.tencent.mm.storage.l4();}')
    f['com/tencent/mm/storage/l4.java'] = 'package com.tencent.mm.storage;public class l4 {public boolean b0(String user){return true;}}'
    f['com/tencent/mm/storage/f9.java'] = f['com/tencent/mm/storage/f9.java'].replace('public class f9 {','public class f9 {public int Ic(long id,e9 message){return 1;}')
    f['gp0/j1.java'] = f['gp0/j1.java'].replace('public static Object v(Class<?> key)', 'public static lp0.a v(Class<?> key)')
    f['tn3/c4.java'] = 'package tn3;public interface c4 extends lp0.a {}'
    f['lp0/a.java'] = 'package lp0;public interface a {}'
    # Add only platform methods called by the port. Coordinates/overlay are explicit test state.
    f['android/view/View.java'] = f['android/view/View.java'].replace('public class View implements ViewParent {', '''public class View implements ViewParent {
 private float elevation;public float getElevation(){return elevation;}public void setElevation(float n){elevation=n;}public float getZ(){return elevation;}
 public void bringToFront(){}public void getLocationOnScreen(int[] p){p[0]=left;p[1]=top;}public void getLocationInWindow(int[] p){getLocationOnScreen(p);}
 public boolean getGlobalVisibleRect(android.graphics.Rect r){r.left=left;r.top=top;r.right=left+width;r.bottom=top+height;return isShown();}
 public ViewOverlay getOverlay(){return overlay;}private final ViewOverlay overlay=new ViewOverlay();
''')
    f['android/view/ViewOverlay.java'] = 'package android.view;public class ViewOverlay {public final java.util.Set<View> views=new java.util.HashSet<>();public void add(View v){views.add(v);}public void remove(View v){views.remove(v);}}'
    f['android/view/ViewGroupOverlay.java'] = 'package android.view;public class ViewGroupOverlay extends ViewOverlay {}'
    f['android/view/ViewGroup.java'] = f['android/view/ViewGroup.java'].replace('public class ViewGroup extends View {', 'public class ViewGroup extends View {private final ViewGroupOverlay overlay=new ViewGroupOverlay();@Override public ViewGroupOverlay getOverlay(){return overlay;}')
    f['android/view/View.java'] = f['android/view/View.java'].replace('UNSPECIFIED=0,AT_MOST=', 'EXACTLY=1073741824,UNSPECIFIED=0,AT_MOST=')
    f['android/graphics/Color.java'] = '''package android.graphics;public class Color {public static final int WHITE=-1,BLACK=0xff000000,TRANSPARENT=0;public static int rgb(int r,int g,int b){return 0xff000000|(r<<16)|(g<<8)|b;}public static int red(int c){return c>>16&255;}public static int green(int c){return c>>8&255;}public static int blue(int c){return c&255;}}'''
    f['android/util/TypedValue.java'] = f['android/util/TypedValue.java'].replace('COMPLEX_UNIT_SP=2', 'COMPLEX_UNIT_DIP=1,COMPLEX_UNIT_SP=2')
    f['android/widget/TextView.java'] = f['android/widget/TextView.java'].replace('getCurrentTextColor(){return 0;}', 'getCurrentTextColor(){return colors==null?0:colors.getDefaultColor();}')
    f['android/graphics/drawable/Drawable.java'] = f['android/graphics/drawable/Drawable.java'].replace('public class Drawable {', 'public class Drawable {public static class ConstantState {public Drawable newDrawable(){return new Drawable();}}public ConstantState getConstantState(){return new ConstantState();}public Drawable mutate(){return this;}')
    f['android/view/ViewPropertyAnimator.java'] = '''package android.view;public class ViewPropertyAnimator {private final View view;private Runnable end;public ViewPropertyAnimator(View view){this.view=view;}public void cancel(){end=null;}public ViewPropertyAnimator translationX(float x){view.setTranslationX(x);return this;}public ViewPropertyAnimator translationY(float y){view.setTranslationY(y);return this;}public ViewPropertyAnimator alpha(float a){view.setAlpha(a);return this;}public ViewPropertyAnimator setDuration(long v){return this;}public ViewPropertyAnimator withEndAction(Runnable action){end=action;return this;}public void start(){if(end!=null){var r=end;end=null;r.run();}}}'''
    f['com/tencent/mm/storage/l4.java'] = 'package com.tencent.mm.storage;public class l4 {public static final java.util.List<String> marked=new java.util.ArrayList<>();public boolean b0(String user){marked.add(user);return true;}}'
    f['android/content/ContentValues.java'] = f['android/content/ContentValues.java'].replace('public boolean containsKey', 'public void put(String key,Integer value){super.put(key,value);}public void put(String key,String value){super.put(key,value);}public boolean containsKey')
    f['com/tencent/wcdb/compat/SQLiteDatabase.java'] = f['com/tencent/wcdb/compat/SQLiteDatabase.java'].replace('public class SQLiteDatabase {', 'public class SQLiteDatabase {public static java.util.function.Predicate<android.content.ContentValues> updateCheck;').replace('public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){return 1;}', 'public int updateWithOnConflict(String t,ContentValues v,String w,String[] a,int c){if(updateCheck!=null&&!updateCheck.test(v))throw new AssertionError("Unexpected update");return 1;}')
    f['android/content/Context.java'] = f['android/content/Context.java'].replace('public Object getSystemService(String name){return new android.content.ClipboardManager();}', 'public static final android.app.NotificationManager notifications=new android.app.NotificationManager();public Object getSystemService(String name){return name.equals("notification")?notifications:new android.content.ClipboardManager();}')
    f['android/app/NotificationManager.java'] = 'package android.app;public class NotificationManager {public int cancelled;public void cancelAll(){cancelled++;}}'
    return f
