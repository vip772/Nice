"""Current-tree SDK/API102 compilation and real group-history installer/lifecycle checks.
Android/WeChat bodies and native entry are explicit fixtures, not device acceptance.
Reuses the reviewed profile boundary, without changing its existing checks.
"""
from pathlib import Path
import ast
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_profile_extension.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'run':
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = dict(namespace['fixtures'])
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
fixtures['android/content/Intent.java'] = fixtures['android/content/Intent.java'].replace(
    'public class Intent {', 'public class Intent {public Class<?> component; public Intent(){} public Intent(Context context,Class<?> type){component=type;}')
fixtures['android/app/Activity.java'] = fixtures['android/app/Activity.java'].replace(
    'public boolean isFinishing()', 'public android.content.Intent launched;public void startActivity(android.content.Intent value){launched=value;}public boolean isFinishing()')
fixtures['android/view/Window.java'] = '''package android.view;public class Window {
 public View decor; public View getDecorView(){return decor;}}
'''
fixtures['android/widget/ListAdapter.java'] = 'package android.widget;public interface ListAdapter {}'
fixtures['android/widget/ListView.java'] = '''package android.widget;
public class ListView extends android.view.ViewGroup {
 public ListAdapter adapter; public ListView(android.content.Context c){super(c);}
 public ListAdapter getAdapter(){return adapter;}}
'''
fixtures['com/tencent/mm/ui/base/preference/g0.java'] = fixtures['com/tencent/mm/ui/base/preference/g0.java'].replace(
    'implements q', 'implements q, android.widget.ListAdapter').replace(
    'public int notifications;', '''public int notifications;
    public int getCount(){return entries.size();} public Object getItem(int index){return entries.get(index);}
    public boolean failRemove,failAfterAdd;''').replace(
    'entries.add(index, value);', 'entries.add(index, value);if(failAfterAdd)throw new IllegalStateException("Insert fixture");').replace(
    'boolean removed = entries.remove(value);', 'if(failRemove)throw new IllegalStateException("Remove fixture");boolean removed = entries.remove(value);')
fixtures['com/tencent/mm/plugin/profile/ui/ContactInfoUI.java'] = '''package com.tencent.mm.plugin.profile.ui;
public class ContactInfoUI extends android.app.Activity {
 public com.tencent.mm.ui.base.preference.g0 screen=new com.tencent.mm.ui.base.preference.g0();
 public int initCalls,clickCalls;public boolean failInit;
 public void initView(){initCalls++;if(failInit)throw new IllegalArgumentException("Host init fixture");}
 public com.tencent.mm.ui.base.preference.q getPreferenceScreen(){return screen;}
 public boolean onPreferenceTreeClick(com.tencent.mm.ui.base.preference.q q,com.tencent.mm.ui.base.preference.Preference p){clickCalls++;return false;}}
'''
fixtures['com/tencent/mm/chatroom/ui/SelectedMemberChattingRecordUI.java'] = '''package com.tencent.mm.chatroom.ui;
public class SelectedMemberChattingRecordUI extends android.app.Activity {}'''
fixtures['com/tencent/mm/ui/chatting/ChattingUIFragment.java'] = '''package com.tencent.mm.ui.chatting;
public class ChattingUIFragment {
 public String talker="room@chatroom";public int enter,exit;
 public String getStringExtra(String key){return talker;}public void a1(){enter++;} public void c1(){exit++;}}
'''

def run(work):
    sdk = work / 'sdk'
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    print('PASS current core/runtime production SDK/API102 compilation', flush=True)
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend((root / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java',
                  root / 'scripts/fixtures/group-history/GroupMemberHistoryRuntimeChecks.java',
                  root / 'core/src/test/java/com/nice/mm/core/GroupMemberHistoryChecks.java'))
    cp = ':'.join(map(str, [work, sdk, *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    for entry in ('com.nice.mm.core.GroupMemberHistoryChecks', 'com.nice.mm.runtime.GroupMemberHistoryRuntimeChecks'):
        subprocess.run(['java', '-Dnice.profile.files=' + str(work / 'files'),
                        '-cp', os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp,
                        entry], check=True, timeout=60)

with tempfile.TemporaryDirectory(prefix='nice-group-history-') as temporary:
    run(Path(temporary))
print('PASS group history checks; no Gradle/APK/R8, WeChat operation or device acceptance')
