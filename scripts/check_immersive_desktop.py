"""Current immersive draw callbacks at the native mini-program desktop visibility boundary.
Android/3180 method bodies are explicit JVM doubles, not ART or pixel acceptance.
Requires an SDK whose recorded production inputs match the current working tree.
"""
from pathlib import Path
import argparse
import ast
import json
import subprocess
import tempfile
from custom_balance_fixtures import fixtures as balance
from balance_coexistence_fixtures import extend as base_extend
from profile_extension_fixtures import extend as profile
from message_details_fixtures import extend as message
from swipe_quote_fixtures import extend as swipe
from forward_fixtures import extend as forward
from game_emoji_fixtures import extend as game
from quick_terminate_fixtures import extend as terminate
from home_extension_fixtures import extend as home
from immersive_runtime_fixtures import extend as immersive
from first_chat_fixtures import extend as first_chat
from sdk_validation import load_sdk

ROOT = Path(__file__).resolve().parents[1]


def platform_fixtures():
    # Reuse the existing installation harness declarations without running its broad suite.
    source = ROOT / 'scripts/check_payment_installation_budget.py'
    nodes = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.With):
            break
        nodes.append(node)
    namespace = {'__file__': str(source)}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
    fixtures = namespace['fixtures']
    fixtures.update(balance())
    fixtures = first_chat(immersive(home(terminate(game(forward(swipe(message(profile(
        base_extend(fixtures, ROOT))))))))))
    container = 'com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java'
    body = fixtures[container]
    end = body.rfind('}')
    fixtures[container] = body[:end] + 'public b0 d; public android.view.View y;\n' + body[end:]
    fixtures['com/tencent/mm/plugin/taskbar/ui/t.java'] = '''package com.tencent.mm.plugin.taskbar.ui;
public interface t { android.view.View a(); int getFirstVisiblePosition(); }
'''
    fixtures['com/tencent/mm/plugin/taskbar/ui/b0.java'] = '''package com.tencent.mm.plugin.taskbar.ui;
/** Visibility body follows 3180 b0.k() Smali; other method bodies are installation doubles. */
public class b0 {
    public final android.content.Context d;
    public final t f;
    public final TaskBarContainer g;
    public int n;
    public boolean P, x0, I;
    public android.view.View u, v;
    public com.tencent.mm.plugin.multitask.ui.bg.DynamicBgContainer q;
    public b0(android.content.Context context, t scroll, TaskBarContainer container) {
        d = context; f = scroll; g = container;
    }
    public boolean k() { return g.getBottom() >= n + 10 && f.getFirstVisiblePosition() == 0; }
    public void y(float value) {}
    public void f(int a, int b, int c) {}
    public void m(boolean a, boolean b, int c, int d) {}
    public void n(boolean value) {P=false;}
    public void onScrollStateChanged(android.widget.AbsListView list,int state) {if(state==0)x0=false;}
    public void b(int reason) {I=true;x0=true;}
}
'''
    for name in ('com/tencent/mm/dynamicbackground/view/GradientColorBackgroundView',
                 'com/tencent/mm/plugin/taskbar/ui/TaskBarBottomView'):
        package, simple = name.rsplit('/', 1)
        fixtures[name + '.java'] = f'''package {package.replace('/', '.')};
public class {simple} extends android.view.View {{
    public {simple}(android.content.Context context) {{ super(context); }}
    public {simple}(android.content.Context context, android.util.AttributeSet attrs) {{ super(context); }}
    public void onDraw(android.graphics.Canvas canvas) {{}}
}}
'''
    fixtures['com/tencent/mm/ui/conversation/MainUIView.java'] = '''package com.tencent.mm.ui.conversation;
public class MainUIView extends android.widget.RelativeLayout {
    public MainUIView(android.content.Context context, android.util.AttributeSet attrs) { super(context); }
}
'''
    name = 'android/widget/AbsListView.java'
    body = fixtures[name]
    end = body.rfind('}')
    fixtures[name] = body[:end] + 'public interface OnScrollListener {int SCROLL_STATE_IDLE=0;}\n' + body[end:]
    return fixtures


def run(work, sdk_directory):
    sdk, dependencies = load_sdk(sdk_directory)
    platform, native, tests = (work / name for name in ('platform', 'native', 'tests'))
    work.mkdir(parents=True, exist_ok=True)
    paths = []
    for name, body in platform_fixtures().items():
        path = platform / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        paths.append(path)
    paths += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in
              ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    for folder in ('balance', 'message', 'forward', 'gameemoji', 'terminate', 'home'):
        paths += [path for path in (ROOT / 'scripts/fixtures' / folder).glob('*.java')
                  if path.name not in ('SnsFakeSharedChecks.java', 'PlPlusMenuChecks.java')]
    json_jar = Path('/tmp/join-json-20240303.jar')
    cp = ':'.join(map(str, [platform, tests, native, sdk, json_jar, *dependencies]))

    def command(label, arguments):
        log = work / (label + '.log')
        with log.open('w') as output:
            result = subprocess.run(arguments, cwd=ROOT, stdout=output,
                                    stderr=subprocess.STDOUT, timeout=120)
        print(f'{label}: {result.returncode}; log={log}', flush=True)
        if result.returncode:
            print(log.read_text()[-7000:], flush=True)
            raise SystemExit(result.returncode)

    fixture_root = ROOT / 'scripts/fixtures/immersive'
    exports = 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    command('compile-native-generator', ['javac', '--add-exports', exports, '-cp', cp,
            '-d', str(tests), str(fixture_root / 'ImmersiveNativeFixtures.java')])
    inventory = ROOT / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json'
    command('generate-native', ['java', '--add-exports', exports, '-cp', cp,
                                'ImmersiveNativeFixtures', str(inventory), str(native), '--desktop-state'])
    command('compile-platform', ['javac', '--release', '17', '-cp', cp, '-d', str(platform),
                                 *map(str, paths)])
    alias = platform / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    runtime_cp = ':'.join(map(str, [platform, tests, native, sdk, json_jar, *dependencies]))
    command('compile-desktop', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests),
                               str(fixture_root / 'ImmersiveDesktopChecks.java'),
                               str(fixture_root / 'ImmersiveInstallRegressionChecks.java')])
    command('runtime', ['java', '-ea', '-Djava.awt.headless=true',
                       '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                       '-Dnice.install.files=' + str(work / 'host-files'), '-cp', runtime_cp,
                       'com.nice.mm.runtime.ImmersiveDesktopChecks'])
    print((work / 'runtime.log').read_text(), end='')
    # Installation suite requires retained native declarations before smaller behavior doubles.
    install_cp = ':'.join(map(str, [native, platform, tests, sdk, json_jar, *dependencies]))
    command('installation', ['java', '-ea', '-Djava.awt.headless=true',
                            '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                            '-Dnice.install.files=' + str(work / 'host-files-install'), '-cp', install_cp,
                            'com.nice.mm.runtime.ImmersiveInstallRegressionChecks'])
    print((work / 'installation.log').read_text(), end='')
    (work / 'result.json').write_text(json.dumps({
        'result': 'PASS', 'sdk': str(sdk_directory),
        'boundary': 'JVM Android/WeChat bodies; not ART, pixels or device acceptance',
    }, indent=2) + '\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk-classes', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    args = parser.parse_args()
    if args.work:
        run(args.work, args.sdk_classes)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-immersive-desktop-') as temporary:
            run(Path(temporary), args.sdk_classes)


if __name__ == '__main__':
    main()
