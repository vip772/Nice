"""Dual-build homepage owners against the retained SDK and explicit JVM host/UI doubles.

Use the production manifests for both builds. No candidate grants.
"""
import argparse
import json
import subprocess
from pathlib import Path

from check_immersive_desktop import platform_fixtures
from check_side_panel_mark_read import behavior_sources

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
HOST = RUNTIME / 'host'


def run(*args):
    subprocess.run(list(map(str, args)), cwd=ROOT, check=True)


def platform():
    fixtures = platform_fixtures()
    fixtures['com/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer.java'] = (
        'package com.tencent.mm.plugin.multitask.ui.bg; public class DynamicBgContainer {}')
    key = 'android/text/TextPaint.java'
    fixtures[key] = fixtures[key].rstrip()[:-1] + 'public float measureText(String value){return value.length()*10f;}}'
    # Keep both adapters and both fragment pairs in the same loader. Wrong-build fast paths
    # must not succeed simply because the foreign method could be resolved.
    fixtures['cp5/a1.java'] = (fixtures['jo5/y0.java'].replace('package jo5;', 'package cp5;')
                              .replace('class y0 ', 'class a1 ').replace('void Y(', 'void X('))
    key = 'com/tencent/mm/ui/chatting/ChattingUIFragment.java'
    fixtures[key] = fixtures[key].rstrip()[:-1] + 'public void Z0(){}public void b1(){}}'
    fixtures['com/tencent/mm/ui/component/UIComponentActivity.java'] = '''package com.tencent.mm.ui.component;
public class UIComponentActivity extends android.app.Activity { public void onWindowFocusChanged(boolean focus){} }
'''
    fixtures['com/tencent/mm/ui/HomeUI.java'] = '''package com.tencent.mm.ui;
public class HomeUI { public MainTabUI t = new MainTabUI(); }'''
    fixtures['com/tencent/mm/ui/MainTabUI.java'] = '''package com.tencent.mm.ui;
public class MainTabUI { public int e; }'''
    key = 'com/tencent/mm/ui/LauncherUI.java'
    fixtures[key] = (fixtures[key].replace('extends android.app.Activity {',
                       'extends com.tencent.mm.ui.component.UIComponentActivity { public HomeUI i = new HomeUI();')
                     .replace('public void onWindowFocusChanged(boolean f){}', ''))
    key = 'android/view/View.java'
    fixtures[key] = fixtures[key].rstrip()[:-1] + '''
 public void setSystemGestureExclusionRects(java.util.List<android.graphics.Rect> values){}
 public <T extends View> T findViewWithTag(Object tag){
  if(tag.equals(getTag()))return (T)this;
  if(this instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
   T child=group.getChildAt(i).findViewWithTag(tag);if(child!=null)return child;
  }
  return null;
 }
}'''
    key = 'android/content/res/Resources.java'
    fixtures[key] = fixtures[key].replace('return name.equals("icons_filled_share")?', '''
 if(name.equals("hb"))return 0x7f0a0153;
 if(name.equals("gp"))return 0x7f0a013a;
 if(name.equals("coz"))return 0x7f0a182b;
 return name.equals("icons_filled_share")?''')
    key = 'android/widget/RelativeLayout.java'
    fixtures[key] = fixtures[key].rstrip()[:-1] + '''
 public static class LayoutParams extends ViewGroup.MarginLayoutParams {
  public LayoutParams(int w,int h){super(w,h);} public void addRule(int rule){} public void removeRule(int rule){}
 }
}'''
    fixtures['android/graphics/Typeface.java'] = '''package android.graphics;
public class Typeface {public static final Typeface DEFAULT_BOLD=new Typeface();
 public static Typeface create(String name,int style){return new Typeface();}}
'''
    fixtures['android/view/ViewOutlineProvider.java'] = '''package android.view;
public abstract class ViewOutlineProvider {
 public abstract void getOutline(View v,android.graphics.Outline o);
 public static final ViewOutlineProvider BACKGROUND=new ViewOutlineProvider(){public void getOutline(View v,android.graphics.Outline o){}};
}'''
    key = 'com/nice/mm/runtime/host/HostDirectory.java'
    fixtures[key] = fixtures[key].replace('private final kh5.z wrapper', 'public kh5.z wrapper')
    # Isolate the side drawer's timers, weather, media and graphics. Runtime sessions, launcher,
    # tab policy, duplicate-title ownership and the real lifecycle callbacks remain under test.
    fixtures['com/nice/mm/runtime/host/sidepanel/HomeSidePanelDrawer.java'] = '''package com.nice.mm.runtime.host.sidepanel;
public class HomeSidePanelDrawer {
 public static boolean enabled; public static int attached;
 public HomeSidePanelDrawer(android.app.Activity a, PanelServices owner, kotlin.jvm.functions.Function0<kotlin.Unit> close){}
 public void attachTo(android.view.ViewGroup parent){attached++;}
 public void detach(){attached--;enabled=false;}
 public void setEnabled(boolean value){enabled=value;} public void setActive(boolean value){}
 public void setEdgeEnabled(boolean value){} public void setAvatar(android.graphics.Bitmap value){}
 public void refreshAll(){} public void refreshShortcuts(){} public void refreshTheme(){}
 public void close(boolean animate){} public void toggle(){}
}'''
    return fixtures


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', required=True, type=Path)
    parser.add_argument('--work', required=True, type=Path)
    args = parser.parse_args()
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=False)
    meta = json.loads((args.sdk / 'validation.json').read_text())
    sdk = Path(meta['classes_dir'])
    current, tests = work / 'current', work / 'tests'
    current.mkdir()
    tests.mkdir()
    cp = ':'.join(map(str, [current, sdk, *meta['dependencies']]))
    # Recompile the changed contracts and the real registries. No blanket SDK freshness claim.
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), RUNTIME / 'RuntimeServices.java',
            *RUNTIME.glob('Shared*.java'), HOST / 'versions/HostCapabilityManifest.java',
            HOST / 'home/HomeScrollTitleSuppression.java', RUNTIME / 'platform/MessageStorage.java',
            *(RUNTIME / 'features/home').glob('Home*.java')]
    run('javac', '-J-Xmx384m', '--release', '17', '-cp', cp, '-d', current, *java)
    kotlin = [HOST / 'home' / name for name in ('HomeServices.kt', 'HomeExtensionRuntime.kt', 'HomeContacts.kt')]
    kotlin.extend(HOST / 'sidepanel' / name for name in (
        'PanelServices.kt', 'HomeSidePanelRuntime.kt', 'HomeSidePanelPageLauncher.kt', 'PanelMarkRead.kt'))
    jars = Path('/tmp/nice-homebar-sdk-deps')
    compiler = [jar for rel in ('org/jetbrains/kotlin/kotlin-compiler-embeddable/2.4.20',
                                'org/jetbrains/kotlin/kotlin-stdlib/2.4.20',
                                'org/jetbrains/kotlin/kotlin-script-runtime/2.4.20',
                                'org/jetbrains/kotlin/kotlin-reflect/1.6.10',
                                'org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0',
                                'org/jetbrains/annotations/13.0') for jar in (jars / rel).glob('*.jar')]
    kotlinc = ['java', '-Xmx448m', '-cp', ':'.join(map(str, compiler)),
               'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    run(*kotlinc, '-Xfriend-paths=' + str(sdk), '-classpath', cp, '-d', current, *kotlin)
    print('PASS targeted SDK/API102 homepage compilation; retained SDK dependencies', flush=True)
    # Isolate host data/notification doubles from the UI harness, and execute the real operation.
    unread = work / 'unread'
    _, java, owner, checks = behavior_sources(unread)
    behavior_cp = ':'.join(map(str, [unread, current, sdk, jars / 'org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar']))
    run(*kotlinc, '-classpath', behavior_cp, '-d', unread, HOST / 'sidepanel/PanelMarkRead.kt', owner, checks, *java)
    run('javac', '-J-Xmx256m', '--release', '17', '-cp', behavior_cp, '-d', unread, *java)
    run('java', '-Xmx192m', '-ea', '-cp', behavior_cp, 'com.nice.mm.runtime.host.sidepanel.PanelMarkReadChecksKt')
    run_tests(work, tests, cp)


def run_tests(work, tests, cp):
    paths = []
    for name, text in platform().items():
        path = work / 'platform' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    for sub in ('balance', 'message', 'forward', 'gameemoji', 'terminate', 'home'):
        paths.extend(path for path in (ROOT / 'scripts/fixtures' / sub).glob('*.java')
                     if path.name not in ('SnsFakeSharedChecks.java', 'PlPlusMenuChecks.java', 'ChatBinding8080Checks.java'))
    paths.append(ROOT / 'scripts/fixtures/home-profiles/HomeProfileChecks.java')
    runtime = f'{tests}:/tmp/join-json-20240303.jar:{cp}'
    run('javac', '-J-Xmx384m', '--release', '17', '-cp', runtime, '-d', tests, *paths)
    alias = tests / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    run('java', '-Xmx256m', '-ea', '-Djava.awt.headless=true',
        '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
        '-Dnice.install.files=' + str(work / 'host-files'), '-cp', runtime,
        'com.nice.mm.runtime.HomeProfileChecks')


if __name__ == '__main__':
    main()
