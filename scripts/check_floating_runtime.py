"""Current production floating adapters: exact shared hooks, restore ledger and padding.

Uses an explicitly provided completed SDK directory only for unchanged runtime dependencies.
All changed Java adapters/core and Kotlin restoration code are recompiled. Android bodies,
API102 chains and host declarations here are JVM doubles; no ART, pixels, Gradle or APK.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True)
args = parser.parse_args()
assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file()
LIBS = Path('/tmp/pl-kotlin-libs')
DEPS = [args.sdk, Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
        Path('/tmp/nice-stage2/api102.jar'), LIBS / 'kotlin-stdlib-2.4.0.jar']

SOURCES = {
'android/os/Looper.java': '''package android.os;public final class Looper {private static final Looper MAIN=new Looper();private static final Thread THREAD=Thread.currentThread();public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return Thread.currentThread()==THREAD?MAIN:null;}}''',
'android/os/Handler.java': '''package android.os;public final class Handler {private static final java.util.ArrayDeque<Runnable> Q=new java.util.ArrayDeque<>();public static boolean reject;public Handler(Looper l){}public boolean post(Runnable r){if(reject)return false;Q.add(r);return true;}public static void drainOne(){if(!Q.isEmpty())Q.remove().run();}public static void drain(){int n=0;while(!Q.isEmpty()){Q.remove().run();if(++n>1000)throw new AssertionError("unbounded work");}}}''',
'android/os/Build.java': 'package android.os;public final class Build {public static final class VERSION {public static int SDK_INT=31;}public static final class VERSION_CODES {public static final int R=30;}}',
'android/content/Context.java': 'package android.content;public class Context {}',
'android/content/ContextWrapper.java': 'package android.content;public class ContextWrapper extends Context {private final Context base;public ContextWrapper(Context b){base=b;}public Context getBaseContext(){return base;}}',
'android/app/Activity.java': 'package android.app;public class Activity extends android.content.Context {private final android.view.Window window=new android.view.Window(this);public android.view.Window getWindow(){return window;}}',
'android/view/View.java': '''package android.view;public class View {
 public static final int SYSTEM_UI_FLAG_LAYOUT_STABLE=256,SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN=1024,SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION=512;
 private final android.content.Context context;public View(android.content.Context c){context=c;}public android.content.Context getContext(){return context;}private WindowInsets insets;public WindowInsets getRootWindowInsets(){return insets;}public void setRootWindowInsets(WindowInsets v){insets=v;}
 private final java.util.Map<Integer,Object> tags=new java.util.HashMap<>();public Object getTag(int k){return tags.get(k);}public void setTag(int k,Object v){if(v==null)tags.remove(k);else tags.put(k,v);}
 private android.graphics.drawable.Drawable background,foreground;public boolean failBackground;public android.graphics.drawable.Drawable getBackground(){return background;}public void setBackground(android.graphics.drawable.Drawable d){if(failBackground)throw new IllegalStateException("fixture failure");background=d;}public android.graphics.drawable.Drawable getForeground(){return foreground;}public void setForeground(android.graphics.drawable.Drawable d){foreground=d;}
 private ViewOutlineProvider outline;public ViewOutlineProvider getOutlineProvider(){return outline;}public void setOutlineProvider(ViewOutlineProvider o){outline=o;}
 private android.animation.StateListAnimator animator;public android.animation.StateListAnimator getStateListAnimator(){return animator;}public void setStateListAnimator(android.animation.StateListAnimator a){animator=a;}
 private boolean clip,fits;public boolean getClipToOutline(){return clip;}public void setClipToOutline(boolean v){clip=v;}public boolean getFitsSystemWindows(){return fits;}public void setFitsSystemWindows(boolean v){fits=v;}
 private float elevation,x,y,z,alpha=1;public float getElevation(){return elevation;}public void setElevation(float v){elevation=v;}public float getTranslationX(){return x;}public void setTranslationX(float v){x=v;}public float getTranslationY(){return y;}public void setTranslationY(float v){y=v;}public float getTranslationZ(){return z;}public void setTranslationZ(float v){z=v;}public float getAlpha(){return alpha;}public void setAlpha(float v){alpha=v;}
 private int visibility,flags,l,t,r,b;public int getVisibility(){return visibility;}public void setVisibility(int v){visibility=v;}public int getSystemUiVisibility(){return flags;}public void setSystemUiVisibility(int v){flags=v;}
 public int getPaddingLeft(){return l;}public int getPaddingTop(){return t;}public int getPaddingRight(){return r;}public int getPaddingBottom(){return b;}public void setPadding(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
 private ViewGroup.LayoutParams params;public ViewGroup.LayoutParams getLayoutParams(){return params;}public void setLayoutParams(ViewGroup.LayoutParams p){params=p;}
}''',
'android/view/WindowInsets.java': 'package android.view;public final class WindowInsets {public static final class Type {public static int statusBars(){return 1;}}public static final class Insets {public final int top;public Insets(int t){top=t;}}public final int systemWindowInsetTop;private final int modernTop;public WindowInsets(int legacy,int modern){systemWindowInsetTop=legacy;modernTop=modern;}public Insets getInsetsIgnoringVisibility(int type){return new Insets(modernTop);}}',
 'android/view/ViewGroup.java': '''package android.view;public class ViewGroup extends View {public ViewGroup(android.content.Context c){super(c);}public static class LayoutParams {public int width,height;}public static class MarginLayoutParams extends LayoutParams {public int leftMargin,topMargin,rightMargin,bottomMargin;}private boolean children=true,padding=true;public boolean getClipChildren(){return children;}public void setClipChildren(boolean b){children=b;}public boolean getClipToPadding(){return padding;}public void setClipToPadding(boolean b){padding=b;}}''',
'android/view/Window.java': '''package android.view;public class Window {private final View decor;public Window(android.content.Context c){decor=new View(c);}public View getDecorView(){return decor;}public android.content.Context getContext(){return decor.getContext();}private boolean fits=true,statusContrast=true,navContrast=true;private int status=11,nav=12,divider=13;public boolean decorFitsSystemWindows(){return fits;}public void setDecorFitsSystemWindows(boolean f){fits=f;}public int getStatusBarColor(){return status;}public void setStatusBarColor(int v){status=v;}public int getNavigationBarColor(){return nav;}public void setNavigationBarColor(int v){nav=v;}public int getNavigationBarDividerColor(){return divider;}public void setNavigationBarDividerColor(int v){divider=v;}public boolean isStatusBarContrastEnforced(){return statusContrast;}public void setStatusBarContrastEnforced(boolean b){statusContrast=b;}public boolean isNavigationBarContrastEnforced(){return navContrast;}public void setNavigationBarContrastEnforced(boolean b){navContrast=b;}}''',
'android/view/ViewOutlineProvider.java': 'package android.view;public class ViewOutlineProvider {}',
'android/animation/StateListAnimator.java': 'package android.animation;public class StateListAnimator {}',
'android/graphics/drawable/Drawable.java': 'package android.graphics.drawable;public class Drawable {}',
'android/widget/FrameLayout.java': 'package android.widget;public class FrameLayout {public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {public int gravity;}}',
'android/widget/LinearLayout.java': 'package android.widget;public class LinearLayout {public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {public int gravity;public float weight;}}',
'android/widget/RelativeLayout.java': 'package android.widget;public class RelativeLayout {public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {private final int[] rules=new int[22];public int[] getRules(){return rules;}public void addRule(int i,int v){rules[i]=v;}}}',
'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java': 'package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooter {public void onAttachedToWindow(){}public void onDetachedFromWindow(){}}',
 'com/tencent/mm/ui/KeyboardLinearLayout.java': 'package com.tencent.mm.ui;public class KeyboardLinearLayout extends android.view.ViewGroup {public KeyboardLinearLayout(){super(new android.content.Context());}public void onLayout(boolean c,int l,int t,int r,int b){}}',
 'com/tencent/mm/ui/BasePanelKeybordLayout.java': 'package com.tencent.mm.ui;public class BasePanelKeybordLayout extends KeyboardLinearLayout {}',
 'com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java': 'package com.tencent.mm.pluginsdk.ui.chat;public class ChattingUILayout extends com.tencent.mm.ui.BasePanelKeybordLayout {public boolean fitSystemWindows(android.graphics.Rect r){return true;}}',
}

with tempfile.TemporaryDirectory(prefix='nice-floating-behavior-') as temporary:
    out=Path(temporary)
    files=[]
    for name,text in SOURCES.items():
        target=out/'src'/name
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_text(text)
        files.append(target)
    cp=':'.join(map(str,[out,*DEPS]))
    java=list((ROOT/'core/src/main/java').rglob('*.java'))
    java += [P/'RuntimeServices.java', P/'SharedChatBindings.java', P/'SharedFloatingTargets.java', P/'SharedEntryLifecycleTargets.java',
             P/'host/WindowStatusBarHandoff.java', P/'host/WindowLayoutHandoff.java', P/'host/monet/MonetSurfaceHandoff.java']
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(out),*map(str,files+java)],check=True)
    kotlin=[P/'host/floating/FloatingMutationLedger.kt',P/'host/floating/FloatingListPadding.kt',
            P/'host/floating/FloatingStatusBarInsets.kt',P/'host/floating/FloatingReparentPolicy.kt']
    subprocess.run(['java','-Xmx256m','-cp',':'.join(map(str,LIBS.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect',
                    '-jvm-target','17','-classpath',cp,'-d',str(out),*map(str,kotlin)],check=True)
    driver=ROOT/'scripts/fixtures/floating/FloatingRuntimeChecks.java'
    batch_driver=ROOT/'scripts/fixtures/floating/MonetHandoffBatchChecks.java'
    layout_driver=ROOT/'scripts/fixtures/floating/WindowLayoutHandoffChecks.java'
    status_driver=ROOT/'scripts/fixtures/floating/WindowStatusBarHandoffChecks.java'
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(out),str(driver),str(batch_driver),str(layout_driver),str(status_driver)],check=True)
    subprocess.run(['java','-ea','-cp',cp,'com.nice.mm.runtime.FloatingRuntimeChecks'],check=True,timeout=60)
print('PASS current floating production shared hooks, compare-restore and padding; explicit JVM bodies, not installers/ART/pixels/performance')
