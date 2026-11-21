"""Exercise the actual shared home-title suppression helper with bounded JVM View doubles.

No Gradle/APK, native hooks, Android rendering, phone operations or device performance claim.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PRODUCTION = Path("runtime/src/main/java/com/nice/mm/runtime/host/home/HomeScrollTitleSuppression.java")
DRIVER = ROOT / "scripts/fixtures/home-scroll-title/HomeScrollTitleChecks.java"

STUBS = {
    "android/os/Looper.java": r'''package android.os;
public final class Looper {
 private static final Thread OWNER=Thread.currentThread();
 private static final Looper MAIN=new Looper();
 public static Looper getMainLooper(){return MAIN;}
 public static Looper myLooper(){return Thread.currentThread()==OWNER?MAIN:null;}
}''',
    "android/view/View.java": r'''package android.view;
public class View {
 public static final int VISIBLE=0,INVISIBLE=4,GONE=8;
 private int id=-1, visibility=VISIBLE;
 private View parent;
 public View getParent(){return parent;}
 public void fixtureParent(View value){parent=value;}
 public int reads,writes,nativeCalls,failBefore,failAfter;
 public Runnable afterNative=()->{};
 public int getId(){return id;} public void setId(int value){id=value;}
 public int getVisibility(){reads++;return visibility;}
 public void fixtureVisibility(int value){visibility=value;}
 public void setVisibility(int value){fixture.TitleHooks.write(this,value);}
 public void nativeVisibility(int value){
  nativeCalls++;
  if(failBefore>0){failBefore--;throw fixture.TitleHooks.BEFORE;}
  visibility=value;writes++;
  if(failAfter>0){failAfter--;throw fixture.TitleHooks.AFTER;}
  afterNative.run();
 }
}''',
    "android/widget/RelativeLayout.java": r'''package android.widget;
public class RelativeLayout extends android.view.View { public RelativeLayout(){} }''',
    "android/widget/FrameLayout.java": r'''package android.widget;
public class FrameLayout extends android.view.View {}''',
    "com/tencent/mm/plugin/taskbar/ui/s.java": r'''package com.tencent.mm.plugin.taskbar.ui;
public interface s {}''',
    "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java": r'''package com.tencent.mm.plugin.taskbar.ui;
public class TaskBarContainer extends android.widget.RelativeLayout implements s {
 public android.view.View n, o, p;
}''',
    "com/tencent/mm/ui/conversation/ConversationListView.java": r'''package com.tencent.mm.ui.conversation;
public class ConversationListView extends android.view.View { public com.tencent.mm.plugin.taskbar.ui.s i; }''',
    "com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.java": r'''package com.tencent.mm.ui.conversation.recycler;
public class ConversationRecyclerView extends android.view.View { public com.tencent.mm.plugin.taskbar.ui.s Y2; }''',
    "fixture/TitleHooks.java": r'''package fixture;
import android.view.View;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.host.home.HomeScrollTitleSuppression;
public final class TitleHooks {
 public static int wrappers=2;
 public static final IllegalStateException BEFORE=new IllegalStateException("native before write");
 public static final IllegalStateException AFTER=new IllegalStateException("native after write");
 public static void write(View view,int value){
  Object[] args={value};
  try{dispatch(view,args,wrappers);}catch(Throwable failure){raise(failure);}
 }
 private static Object dispatch(View view,Object[] args,int depth)throws Throwable{
  if(depth==0){view.nativeVisibility((Integer)args[0]);return null;}
  return HomeScrollTitleSuppression.intercept(new FeatureInvocation(){
   boolean proceeded;
   public Object receiver(){return view;}
   public int argumentCount(){return 1;}
   public Object argument(int index){return args[index];}
   public void argument(int index,Object value){args[index]=value;}
   public Object proceed()throws Throwable{
    if(proceeded)throw new AssertionError("same invocation proceeded twice");
    proceeded=true;return dispatch(view,args,depth-1);
   }
   public Object proceedWith(Object receiver,Object[] replacement)throws Throwable{
    if(receiver!=view||replacement.length!=1)throw new AssertionError("unexpected receiver replacement");
    args[0]=replacement[0];return proceed();
   }
  });
 }
 public static void raise(Throwable failure){
  if(failure instanceof RuntimeException e)throw e;
  if(failure instanceof Error e)throw e;
  throw new RuntimeException(failure);
 }
}''',
}


def main():
    with tempfile.TemporaryDirectory(prefix="nice-home-scroll-title-") as temporary:
        work = Path(temporary)
        sources = []
        for name, content in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
            sources.append(path)
        sources += [ROOT / PRODUCTION, ROOT / "core/src/main/java/com/nice/mm/core/feature/FeatureInvocation.java", DRIVER]
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(work / "classes"), *map(str, sources)], check=True)
        return subprocess.run(["java", "-ea", "-cp", str(work / "classes"), "com.nice.mm.runtime.host.home.HomeScrollTitleChecks"]).returncode


if __name__ == "__main__":
    raise SystemExit(main())
