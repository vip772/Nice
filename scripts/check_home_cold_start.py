"""Cold late-install regressions: actual Nice installers, explicit native/Android doubles.
Native lookup contracts are separately documented in docs/evidence/home-cold-start-20261206.
These checks do not identify a device's historical failure or prove ART/pixels/performance.
"""
from pathlib import Path
import argparse
import ast
import os
import subprocess
from sdk_validation import load_sdk

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--work', type=Path, required=True)
parser.add_argument('--case', choices=('home', 'immersive', 'all'), default='all')
args = parser.parse_args()
classes, dependencies = load_sdk(args.sdk_classes)
# Use the established functional platform fixtures without running that suite's full compiler.
source = ROOT / 'scripts/check_immersive_first_chat.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = dict(namespace['fixtures'])
# Real 3180 HomeUI -> MainTabUI.g() reads o[e] without creating a fragment. The old
# fixtures omitted that chain and manually injected every page's root into Nice.
fixtures['com/tencent/mm/ui/base/CustomViewPager.java'] = 'package com.tencent.mm.ui.base;public class CustomViewPager extends android.view.ViewGroup {public CustomViewPager(android.content.Context c){super(c);}}'
fixtures['com/tencent/mm/ui/MMFragment.java'] = '''package com.tencent.mm.ui;
public class MMFragment {
 public android.view.View root; public android.app.Activity activity;
 public android.view.View getView(){return root;}
 public android.app.Activity getActivity(){return activity;}
}
'''
for name in ('com/tencent/mm/ui/conversation/MainUI.java',
             'com/tencent/mm/ui/contact/address/MvvmAddressUIFragment.java',
             'com/tencent/mm/ui/FindMoreFriendsUI.java', 'com/tencent/mm/ui/MoreTabUI.java'):
    text = fixtures[name]
    clazz = name.rsplit('/', 1)[1][:-5]
    fixtures[name] = text.replace('public class ' + clazz + ' {',
                                 'public class ' + clazz + ' extends com.tencent.mm.ui.MMFragment {')
fixtures['com/tencent/mm/ui/HomeUI.java'] = '''package com.tencent.mm.ui;
public class HomeUI {
 public final MainTabUI main=new MainTabUI(); public MainTabUI getMainTabUI(){return main;}
 public void q(){} public void w(){}
}
'''
fixtures['com/tencent/mm/ui/MainTabUI.java'] = '''package com.tencent.mm.ui;
public class MainTabUI {
 public int e; public final java.util.HashMap<Integer,MMFragment> o=new java.util.HashMap<>();
 public MMFragment g(){return o.get(e);} public void a(int i){e=i;} public void c(int i){e=i;}
 public static class TabsAdapter {public void onPageSelected(int i){}}
}
'''
text = fixtures['com/tencent/mm/ui/LauncherUI.java']
end = text.rfind('}')
fixtures['com/tencent/mm/ui/LauncherUI.java'] = text[:end] + '''
 public final HomeUI home=new HomeUI(); public MMFragment cachedFragment;
 public HomeUI getHomeUI(){return home;}
 public MMFragment getCurrentFragmet(){return cachedFragment;}
''' + text[end:]
fixtures['com/tencent/mm/ui/chatting/CachedChatFragment.java'] = '''package com.tencent.mm.ui.chatting;
public class CachedChatFragment extends com.tencent.mm.ui.MMFragment {}
'''
fixtures['com/tencent/mm/ui/KeyboardLinearLayout.java'] = 'package com.tencent.mm.ui;public class KeyboardLinearLayout extends android.view.ViewGroup {public KeyboardLinearLayout(android.content.Context c){super(c);}protected void onLayout(boolean b,int l,int t,int r,int d){}}'
fixtures['com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java'] = 'package com.tencent.mm.pluginsdk.ui.chat;public class ChattingUILayout extends android.widget.FrameLayout {public ChattingUILayout(android.content.Context c){super(c);}public boolean fitSystemWindows(android.graphics.Rect r){return true;}}'
# Resolve the real 3180 content marker rather than the old always-zero resource double.
key = 'android/content/res/Resources.java'
text = fixtures[key]
old = 'return name.equals("icons_filled_share")?shareIcon:0;'
assert text.count(old) == 1
fixtures[key] = text.replace(old, 'return name.equals("imk")?0x7f0a4330:name.equals("icons_filled_share")?shareIcon:0;')
# Exercise the Android getColor contract missing from the older generic fixture.
key = 'android/graphics/drawable/ColorDrawable.java'
text = fixtures[key]
assert text.count('public ColorDrawable(int c){}') == 1
fixtures[key] = text.replace('public ColorDrawable(int c){}',
                            'private final int color;public ColorDrawable(int c){color=c;}public int getColor(){return color;}')
work = args.work.resolve()
if work.exists() and any(work.iterdir()):
    parser.error('--work must be empty; do not reuse compiled platform/test bodies')
platform, native, tests = (work / name for name in ('platform', 'native', 'tests'))
paths = []
for name, text in fixtures.items():
    path = platform / 'sources' / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    paths.append(path)
paths += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in
          ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
for folder in ('balance', 'message', 'forward', 'gameemoji', 'terminate', 'home'):
    paths += [path for path in (ROOT / 'scripts/fixtures' / folder).glob('*.java')
              if path.name not in ('SnsFakeSharedChecks.java', 'HomeColdStartChecks.java')]
json_jar = Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'))
cp = ':'.join(map(str, [platform, tests, classes, json_jar, *dependencies]))
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True)
alias = platform / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
exports = 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
helper = ROOT / 'scripts/fixtures/immersive'
subprocess.run(['javac', '--add-exports', exports, '-cp', cp, '-d', str(tests),
                str(helper / 'ImmersiveNativeFixtures.java')], check=True)
subprocess.run(['java', '--add-exports', exports, '-cp', cp, 'ImmersiveNativeFixtures',
                str(ROOT / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json'),
                str(native)], check=True)
runtime_cp = ':'.join(map(str, [platform, tests, native, classes, json_jar, *dependencies]))
subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests),
                str(helper / 'ImmersiveRuntimeRegressionChecks.java'),
                str(helper / 'ImmersiveWindowOwnershipChecks.java'),
                str(ROOT / 'scripts/fixtures/coldstart/HomeColdStartChecks.java')], check=True)
cases = ('home', 'immersive') if args.case == 'all' else (args.case,)
results = []
for case in cases:
    result = subprocess.run(['java', '-ea', '-Djava.awt.headless=true',
        '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
        '-Dnice.install.files=' + str(work / ('files-' + case)), '-cp', runtime_cp,
        'com.nice.mm.runtime.HomeColdStartChecks', case], timeout=120)
    results.append(result.returncode)
# Validate the exact production source set again; fixtures never count as device evidence.
load_sdk(args.sdk_classes)
if any(results):
    raise SystemExit(1)
print('PASS cold-start local contracts; no device-root-cause, ART, pixels or performance acceptance')
