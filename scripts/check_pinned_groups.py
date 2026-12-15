"""Pinned-group production compilation and API102/SQL/config checks. No Gradle, APK or device work."""
from pathlib import Path
import ast
import json
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_payment_joint_sdk.py'
prefix = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    prefix.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(prefix, type_ignores=[]), str(source), 'exec'), namespace)
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))

def run(work):
    sdk = work / 'sdk'
    sdk.mkdir(exist_ok=True)
    sources, java_sources = kotlin, java
    dependencies = deps
    if retained := os.environ.get('NICE_PINNED_SDK'):
        meta = json.loads((Path(retained) / 'validation.json').read_text())
        if meta['result'] != 'PASS' or meta['changed_inputs']:
            raise ValueError('Expected a successfully compiled SDK dependency snapshot')
        dependencies = [meta['classes_dir'], *meta['dependencies']]
        runtime = root / 'runtime/src/main/java/com/nice/mm/runtime'
        java_sources = [*(root / 'core/src/main/java').rglob('*.java'), *runtime.glob('Shared*.java'),
                        runtime / 'RuntimeServices.java', runtime / 'host/versions/HostCapabilityManifest.java',
                        runtime / 'host/home/HomeScrollTitleSuppression.java', runtime / 'features/groupbar/PinnedGroupFeature.java']
        sources = list((runtime / 'host/groupbar').glob('*.kt'))
    cp = ':'.join(map(str, [sdk, *dependencies]))
    subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, sources + java_sources)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java_sources)], check=True)
    print('PASS', 'targeted pinned SDK/API102' if retained else 'all production core/runtime/script SDK/API102 types', flush=True)
    tests = work / 'runtime-tests'
    tests.mkdir(exist_ok=True)
    paths = [p for p in (root / 'runtime/src/test/java').rglob('*.java')
             if p.parent.name != 'plugin' and p.name not in ('TransferInstallationBudgetChecks.java',
                'PaymentInstallationBudgetChecks.java', 'PluginServiceChecks.java', 'PluginHostChecks.java')]
    for owner in ('android/database/sqlite', 'com/tencent/wcdb/database', 'com/tencent/wcdb/compat'):
        original = root / 'runtime/src/test/java' / owner / 'SQLiteDatabase.java'
        text = original.read_text()
        methods = ''
        if 'insertWithOnConflict' not in text:
            methods += ' public long insertWithOnConflict(String table,String column,android.content.ContentValues values,int conflict){return 7L;}'
        if ' delete(' not in text:
            methods += ' public int delete(String table,String where,String[] args){return 1;}'
        target = tests / 'fixtures' / owner / 'SQLiteDatabase.java'
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text[:text.rfind('}')] + methods + text[text.rfind('}'):])
        paths.remove(original)
        paths.append(target)
    uri = tests / 'fixtures/android/net/Uri.java'
    uri.parent.mkdir(parents=True, exist_ok=True)
    uri.write_text('package android.net;public class Uri {public static Uri parse(String text){return new Uri();}}')
    paths.append(uri)
    for name in ('android/view/ViewGroup.java', 'com/tencent/mm/ui/conversation/ConversationListView.java',
                 'com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.java'):
        package, namepart = name.rsplit('/', 1)
        base = '' if namepart == 'ViewGroup.java' else ' extends android.view.ViewGroup'
        path = tests / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text('package ' + package.replace('/', '.') + ';public class ' + namepart[:-5] + base +
                        '{public boolean dispatchTouchEvent(android.view.MotionEvent event){return true;}}')
        paths.append(path)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, paths)], check=True)
    runtime_cp = str(tests) + ':' + os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp
    for suite in ('PinnedGroupSharingChecks', 'PinnedGroupModelChecks', 'RuntimeHookChecks'):
        subprocess.run(['java', '-cp', runtime_cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=120)
    print('PASS real runtime adapters/ownership and existing direct consumers; native/Android execution is a JVM double', flush=True)
    for modern in (False, True):
        run_installer(work, runtime_cp, modern)


def run_installer(work, runtime_cp, modern):
    from pinned_group_install_fixtures import extend
    install = work / ('install-3220' if modern else 'install')
    declarations = []
    for name, text in extend(root, modern).items():
        path = install / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        declarations.append(path)
    driver = root / 'scripts/fixtures/pinned/PinnedGroupInstallChecks.java'
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(install),
                    *map(str, declarations), str(driver)], check=True)
    subprocess.run(['java', '-Dnice.pinned.modern=' + str(modern).lower(), '-cp', str(install) + ':' + runtime_cp,
                    'com.nice.mm.runtime.PinnedGroupInstallChecks'], check=True, timeout=120)

if os.environ.get('NICE_PINNED_WORK'):
    work = Path(os.environ['NICE_PINNED_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-pinned-groups-') as temporary:
        run(Path(temporary))
