"""Exercise the current native-emoji adapter with explicit Android/3180 reflection doubles.

extend(fixtures) is shared with the full friend-direct runtime suite. It preserves
existing native service branches and declarations; no Nice class is substituted.
No Gradle/APK, device operation, real native service, database engine or network.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / 'scripts/fixtures/friend-direct-native-emoji'
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'


def extend(fixtures):
    """Add the reviewed emoji reflection surface to existing Android/video doubles."""
    f = dict(fixtures)

    def add(name, source):
        current = f[name]
        at = current.rfind('}')
        assert at >= 0, name
        f[name] = current[:at] + '\n' + source + '\n' + current[at:]

    native_source = FIXTURES / 'native.py'
    tree = ast.parse(native_source.read_text())
    native = next(ast.literal_eval(node.value) for node in tree.body
                  if isinstance(node, ast.Assign) and any(isinstance(target, ast.Name) and target.id == 'SOURCES' for target in node.targets))
    for name, source in native.items():
        if name not in f:
            f[name] = source

    # Keep the image/video lookup and its timing callback intact.
    key = 'ph5/n0.java'
    source = f.get(key, 'package ph5;public class n0 {public static Object c(Class type){throw new AssertionError(type);}}')
    pattern = r'(\bc\(Class(?:<[^>]+>)?\s+(\w+)\)\s*\{)'
    source, count = re.subn(pattern, lambda m: m[1] +
        'if(' + m[2] + '==com.tencent.mm.feature.emoji.b0.class)return new com.tencent.mm.feature.emoji.b0();', source, count=1)
    assert count == 1, 'Native service lookup signature changed'
    f[key] = source

    # These declarations may also be supplied by broader native-message fixtures.
    key = 'com/tencent/mm/storage/f9.java'
    if not re.search(r'\bZa\(', f[key]):
        add(key, 'public String Za(String talker){return friendemoji.HostState.partition;}')
    else:
        f[key], count = re.subn(r'(\bZa\(String\s+\w+\)\s*\{)',
            r'\1if(friendemoji.HostState.partition!=null)return friendemoji.HostState.partition;', f[key], count=1)
        assert count == 1, 'Native message partition signature changed'
    key = 'gp0/j1.java'
    if not re.search(r'\bv\(Class', f[key]):
        add(key, 'public static Object v(Class<?> type){return new com.tencent.mm.plugin.messenger.foundation.h2();}')
    marker = 'public android.database.Cursor B(String sql,String[] args){'
    assert marker in f[key], 'Friend-direct read-only query boundary changed'
    f[key] = f[key].replace(marker, marker +
        'if(friendemoji.HostState.handles(sql))return friendemoji.HostState.query(sql,args);', 1)

    # Android ContextWrapper delegates these services on device; the old minimal
    # double intentionally omitted them. Preserve every existing method.
    key = 'android/content/ContextWrapper.java'
    for method, source in (
        ('getResources', 'public android.content.res.Resources getResources(){return getBaseContext().getResources();}'),
        ('getTheme', 'public android.content.res.Resources.Theme getTheme(){return getBaseContext().getTheme();}'),
        ('getSystemService', 'public Object getSystemService(String name){return getBaseContext().getSystemService(name);}'),
    ):
        if method + '(' not in f[key]:
            add(key, source)
    assert not any(name.startswith('com/nice/') for name in f), 'No Nice production substitutions'
    return f


def base_fixtures():
    """Load the same retained platform declarations without running its compiler."""
    from check_friend_direct_runtime import reply_ui_fixtures, reply_native_fixtures, friends, statistics, floating
    source = ROOT / 'scripts/check_immersive_first_chat.py'
    nodes = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
            break
        nodes.append(node)
    namespace = {'__file__': str(source)}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
    fixtures = reply_native_fixtures(reply_ui_fixtures(friends(statistics(floating(namespace['fixtures'])))))
    return fixtures, namespace['libs'], namespace['deps']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    args = parser.parse_args()
    assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), 'Completed production SDK required'
    fixtures, libs, inherited = base_fixtures()
    fixtures = extend(fixtures)
    android = Path(os.environ.get('NICE_ANDROID37_JAR', '/tmp/nice-android37-sdk/android.jar'))
    assert android.is_file(), 'Android SDK37 required'
    deps = [android, *inherited[1:], libs / 'annotations-13.0.jar']
    kotlin = [P / 'host/frienddirect/FriendDirectNativeEmoji.kt']
    java = [P / name for name in ('host/frienddirect/FriendDirectStore.java', 'host/HostDirectory.java',
                                 'host/HostEnvironment.java', 'platform/MessageStorage.java')]
    drivers = [FIXTURES / 'FriendDirectNativeEmojiChecks.java']
    # Some retained Android doubles dispatch unrelated optional callbacks through
    # this existing test helper. It does not replace any Nice production class.
    platform_helpers = [ROOT / 'scripts/fixtures/floating/FloatingInstallerChecks.java',
                        ROOT / 'scripts/fixtures/floating/FloatingNavigationOwner.java']
    inputs = [*kotlin, *java, *drivers, Path(__file__), *sorted(FIXTURES.glob('*.py'))]

    def hashes():
        return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}

    def run(work):
        work.mkdir(parents=True, exist_ok=True)
        overlay, platform, tests = (work / name for name in ('current', 'platform', 'tests'))
        for path in (overlay, platform, tests):
            assert not path.exists() or not any(path.iterdir()), 'Use fresh compiler outputs'
            path.mkdir(parents=True, exist_ok=True)
        before = hashes()
        (work / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
        result = {'returncode': None, 'stages': {}, 'production_substitutions': False,
                  'sdk': str(args.sdk.resolve()), 'input_count': len(before), 'gradle': False, 'apk': False, 'device': False,
                  'boundary': 'Current Nice adapter/store; Android/3180 and in-memory SQL doubles, not ART/R8/native delivery/pixels/performance'}

        def execute(stage, command, timeout=120):
            log = work / (stage + '.log')
            try:
                with log.open('w') as output:
                    process = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
                code = process.returncode
            except subprocess.TimeoutExpired:
                code = 124
            result['stages'][stage] = {'returncode': code, 'log': str(log)}
            (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
            if code:
                result['returncode'] = code
                (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
                print(log.read_text()[-16000:], flush=True)
                raise SystemExit(code)
            print('PASS ' + stage + '; log=' + str(log), flush=True)

        cp = ':'.join(map(str, [overlay, args.sdk, *deps]))
        execute('compile-kotlin', ['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                '-Xfriend-paths=' + str(args.sdk), '-classpath', cp, '-d', str(overlay), *map(str, kotlin + java)])
        execute('compile-java', ['javac', '--release', '17', '-cp', cp, '-d', str(overlay), *map(str, java)])
        sources = []
        for name, text in fixtures.items():
            path = platform / 'sources' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        runtime_cp = ':'.join(map(str, [platform, tests, overlay, args.sdk,
                    Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
        execute('compile-platform', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform),
                                    *map(str, [*sources, *platform_helpers])])
        execute('compile-tests', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)])
        execute('runtime', ['java', '-ea', '-Djava.awt.headless=true',
                '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                '-Dnice.install.files=' + str(work / 'files'), '-cp', runtime_cp,
                'com.nice.mm.runtime.host.frienddirect.FriendDirectNativeEmojiChecks'])
        after = hashes()
        result['changed_inputs'] = [name for name, value in before.items() if after.get(name) != value]
        result['returncode'] = int(bool(result['changed_inputs']))
        (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        assert not result['changed_inputs'], 'Production/checker inputs changed during regression'
        print((work / 'runtime.log').read_text().strip(), flush=True)

    run(args.work or Path(tempfile.mkdtemp(prefix='nice-friend-direct-native-emoji-')))


if __name__ == '__main__':
    main()
