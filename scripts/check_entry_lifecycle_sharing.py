"""Current RuntimeServices/FeatureRegistry precise entry lifecycle and attached sharing.

Pass an explicit SDK classes directory for unchanged dependency types only. All core,
RuntimeServices and top-level Shared* Java are rebuilt from the current worktree. Native
3180 declarations and API102 Chain execution are explicit JVM doubles; no business
renderer, ART, pixels, Gradle, APK, phone or CI acceptance is implied.
"""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = {
    'android/os/Bundle.java': 'package android.os; public class Bundle {}',
    'com/tencent/mm/ui/MoreTabUI.java': '''package com.tencent.mm.ui;
        public class MoreTabUI {
            public void onActivityCreated(android.os.Bundle value) {}
            public void onResume() {}
            public void onActivityCreated(Object value) {}
            public static void onResume(int wrong) {}
            public void onPause() {}
        }''',
    'com/tencent/mm/ui/conversation/MainUI.java': '''package com.tencent.mm.ui.conversation;
        public class MainUI { public void onResume() {} public void onPause() {} }''',
    'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java': '''package com.tencent.mm.pluginsdk.ui.chat;
        public class ChatFooter {
            public ChatFooter(android.content.Context context, android.util.AttributeSet attrs) {}
            public ChatFooter(android.content.Context context, android.util.AttributeSet attrs, int style) {}
            public void onAttachedToWindow() {} public void onDetachedFromWindow() {}
        }''',
    'com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java': '''package com.tencent.mm.pluginsdk.ui.chat;
        public class ChattingUILayout { public boolean fitSystemWindows(android.graphics.Rect value) { return true; } }''',
    'com/tencent/mm/ui/KeyboardLinearLayout.java': '''package com.tencent.mm.ui;
        public class KeyboardLinearLayout { public void onLayout(boolean c,int l,int t,int r,int b) {} }''',
}


def run(sdk, work):
    if not (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
        raise FileNotFoundError('Pass a completed SDK classes directory for unchanged dependency types')
    dependencies = [sdk, Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
                    Path('/tmp/nice-stage2/api102.jar'), Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar')]
    for dependency in dependencies:
        if not dependency.exists():
            raise FileNotFoundError(dependency)
    current, platform = work / 'current', work / 'platform'
    current.mkdir(parents=True, exist_ok=False)
    platform.mkdir(parents=True, exist_ok=False)
    sources = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
    sources += [RUNTIME / 'RuntimeServices.java', *sorted(RUNTIME.glob('Shared*.java')),
                ROOT / 'scripts/fixtures/home/EntryLifecycleSharingChecks.java']
    native = []
    for name, text in FIXTURES.items():
        path = platform / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        native.append(path)
    cp = ':'.join(map(str, [current, *dependencies]))
    result = {'sdk_dependency_types': str(sdk.resolve()), 'production_source_count': len(sources) - 1,
              'current_core_and_shared_runtime_recompiled': True, 'production_substitutions': False,
              'stages': {}, 'boundary': 'JVM native/API102 bodies; not business renderers, ART/R8/pixels/performance'}
    with (work / 'verification.log').open('w') as log:
        for stage, command in [
            ('compile-java', ['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', cp, '-d', str(current),
                              *map(str, native + sources)]),
            ('manager-checks', ['java', '-ea', '-cp', cp, 'com.nice.mm.runtime.EntryLifecycleSharingChecks']),
        ]:
            process = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=120)
            result['stages'][stage] = process.returncode
            (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
            if process.returncode:
                print((work / 'verification.log').read_text()[-18000:], flush=True)
                raise SystemExit(process.returncode)
    print((work / 'verification.log').read_text(), end='', flush=True)
    print('Evidence directory:', work, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    args = parser.parse_args()
    if args.work:
        args.work.mkdir(parents=True, exist_ok=True)
        run(args.sdk.resolve(), args.work.resolve())
    else:
        with tempfile.TemporaryDirectory(prefix='nice-entry-sharing-') as temporary:
            run(args.sdk.resolve(), Path(temporary))
