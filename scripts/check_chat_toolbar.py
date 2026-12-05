"""Targeted chat-toolbar regression entry point; no Gradle/APK/phone/CI operation.

sharing executes the real shared target predicate/order and SharedChatBindings manager
with explicit Android declarations and a counted native installer. Other suites are
added only once the corresponding production API exists; missing implementations
are errors, never successful skips. SDK/Compose compilation remains available through
NICE_SDK_OUTPUT=<fresh-directory> python3 scripts/check_payment_page_sdk.py.
"""
from pathlib import Path
import argparse
from datetime import datetime, timezone
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CORE = ROOT / 'core/src/main/java'
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = ROOT / 'scripts/fixtures/chattoolbar'
SHARING_DECLARATIONS = {
    'android/content/Context.java': 'package android.content; public class Context {}',
    'android/util/AttributeSet.java': 'package android.util; public interface AttributeSet {}',
    'android/os/Bundle.java': 'package android.os; public class Bundle {}',
    'android/graphics/Rect.java': 'package android.graphics; public class Rect {}',
    'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java': '''package com.tencent.mm.pluginsdk.ui.chat;
public class ChatFooter {
 public ChatFooter(android.content.Context c) {}
 public ChatFooter(android.content.Context c,android.util.AttributeSet a) {}
 public ChatFooter(android.content.Context c,android.util.AttributeSet a,int style) {}
 public void onAttachedToWindow() {}
}''',
    'com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java': '''package com.tencent.mm.pluginsdk.ui.chat;
public class ChattingUILayout {
 public boolean fitSystemWindows(android.graphics.Rect rect) {return true;}
}''',
    'com/tencent/mm/ui/KeyboardLinearLayout.java': '''package com.tencent.mm.ui;
public class KeyboardLinearLayout {public void onLayout(boolean changed,int l,int t,int r,int b) {}}''',
}


class Checks:
    def __init__(self, report):
        self.report = report
        self.results = []
        if report: report.mkdir(parents=True, exist_ok=True)

    def command(self, args, label, timeout=180):
        args = list(map(str, args))
        print('RUN ' + label, flush=True)
        result = subprocess.run(args, cwd=ROOT, text=True, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, timeout=timeout)
        print(result.stdout, end='' if result.stdout.endswith('\n') else '\n', flush=True)
        self.results.append({'label': label, 'command': args, 'exit_code': result.returncode,
                             'finished_at_utc': datetime.now(timezone.utc).isoformat(),
                             'output': result.stdout})
        if self.report:
            (self.report / (label + '.log')).write_text(result.stdout)
            (self.report / 'results.json').write_text(json.dumps(self.results, ensure_ascii=False, indent=2) + '\n')
        result.check_returncode()

    def actions(self, work, sdk_output):
        from check_chat_toolbar_runtime import run
        production = RUNTIME / 'host/chattoolbar/ChatToolbarRuntime.kt'
        runtime = sdk_output / 'runtime'
        compiled = runtime / 'com/nice/mm/runtime/host/chattoolbar/ChatToolbarRuntime$NativeTool.class'
        validation = sdk_output / 'validation.json'
        if not production.is_file() or not compiled.is_file() or not validation.is_file():
            raise AssertionError('actions needs a complete fresh NICE_SDK_OUTPUT with the real compiled owner and validation.json')
        metadata = json.loads(validation.read_text())
        if metadata.get('result') != 'PASS':
            raise AssertionError('actions requires successful complete SDK/Compose validation')
        if str(production.relative_to(ROOT)) not in metadata['inputs'] or metadata['changed_inputs']:
            raise AssertionError('SDK validation did not include this production runtime unchanged')
        if production.stat().st_mtime_ns > validation.stat().st_mtime_ns:
            raise AssertionError('Production runtime changed after SDK validation; recompile it before action checks')
        run(self, work / 'owner', runtime)

    def core(self, work):
        output = work / 'core'; output.mkdir(parents=True, exist_ok=True)
        sources = sorted(CORE.rglob('*.java')) + [FIXTURES / 'ChatToolbarSourceChecks.java']
        self.command(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', output, *sources], 'core-compile')
        self.command(['java', '-ea', '-cp', output, 'com.nice.mm.core.ChatToolbarSourceChecks'], 'core-source-behavior')

    def glyph(self, work):
        from check_message_menu_grid import kotlin_environment
        from fixtures.chattoolbar.glyph_fixtures import SOURCES
        production = RUNTIME / 'host/chattoolbar/ChatToolbarGlyph.kt'
        if not production.is_file():
            raise AssertionError('Production toolbar Drawable is missing')
        jars, stdlib = kotlin_environment(Path('/tmp/pl-kotlin-libs'))
        compiler = ['java', '-Xmx256m', '-cp', ':'.join(map(str, jars)),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
        sdk = work / 'glyph-sdk'; sdk.mkdir(parents=True, exist_ok=True)
        sdk_classpath = ':'.join(map(str, [*stdlib, Path('/usr/lib/android-sdk/platforms/android-36/android.jar')]))
        self.command([*compiler, '-classpath', sdk_classpath, '-d', sdk, production], 'glyph-sdk-compile')
        sources = []
        for name, text in SOURCES.items():
            path = work / 'glyph-src' / name; path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text); sources.append(path)
        output = work / 'glyph'; output.mkdir(parents=True, exist_ok=True)
        self.command([*compiler, '-classpath', ':'.join(map(str, stdlib)), '-d', output,
                      *sources, production, FIXTURES / 'GlyphChecks.kt'], 'glyph-counted-compile')
        self.command(['java', '-ea', '-cp', ':'.join(map(str, [output, *stdlib])),
                      'com.nice.mm.runtime.host.chattoolbar.GlyphChecksKt'], 'glyph-counted-behavior')

    def chip(self, work):
        from check_message_menu_grid import kotlin_environment
        from fixtures.chattoolbar.chip_fixtures import SOURCES
        production = RUNTIME / 'host/chattoolbar/ChatToolbarNewMessagePosition.kt'
        if not production.is_file():
            raise AssertionError('Production chip coordinator is missing; no copied test implementation substitutes it')
        sources = []
        for name, text in SOURCES.items():
            path = work / 'chip-src' / name; path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text); sources.append(path)
        jars, stdlib = kotlin_environment(Path('/tmp/pl-kotlin-libs'))
        output = work / 'chip'; output.mkdir(parents=True, exist_ok=True)
        self.command(['java', '-Xmx256m', '-cp', ':'.join(map(str, jars)),
                      'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
                      '-jvm-target', '17', '-classpath', ':'.join(map(str, stdlib)), '-d', output,
                      *sources, production, FIXTURES / 'ChipChecks.kt'], 'chip-compile')
        self.command(['java', '-ea', '-cp', ':'.join(map(str, [output, *stdlib])),
                      'com.nice.mm.runtime.host.chattoolbar.ChipChecksKt'], 'chip-geometry-lifecycle')

    def sharing(self, work):
        declarations = []
        for name, text in SHARING_DECLARATIONS.items():
            path = work / 'sharing-src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text + '\n')
            declarations.append(path)
        output = work / 'sharing'; output.mkdir(parents=True, exist_ok=True)
        sources = sorted(CORE.rglob('*.java')) + [RUNTIME / name for name in
                ('SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java')]
        sources += declarations + [FIXTURES / 'ChatToolbarSharingChecks.java']
        self.command(['javac', '--release', '17', '-Xlint:all,-try', '-Werror', '-d', output, *sources], 'sharing-compile')
        self.command(['java', '-ea', '-cp', output, 'com.nice.mm.runtime.ChatToolbarSharingChecks'], 'sharing-behavior')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--suite', choices=('all', 'core', 'sharing', 'chip', 'glyph', 'actions'), default='all')
    parser.add_argument('--sdk-output', type=Path, help='Complete fresh NICE_SDK_OUTPUT, required for actions/all')
    parser.add_argument('--work', type=Path, help='Preserve compiler output in a fresh directory')
    parser.add_argument('--report-dir', type=Path, help='Write actual commands, exit codes and logs')
    args = parser.parse_args()
    checks = Checks(args.report_dir)
    selected = ('core', 'sharing', 'chip', 'glyph', 'actions') if args.suite == 'all' else (args.suite,)
    if 'actions' in selected and args.sdk_output is None:
        parser.error('--sdk-output must name a complete fresh SDK compilation for actions/all')
    def run(work):
        for name in selected:
            if name == 'actions': checks.actions(work, args.sdk_output)
            else: getattr(checks, name)(work)
    if args.work:
        args.work.mkdir(parents=True, exist_ok=False)
        run(args.work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-chat-toolbar-') as folder:
            run(Path(folder))


if __name__ == '__main__':
    main()
