"""Current SNS menu/media boundaries on both profiles; forwarding is not admitted by this check.

Uses the actual ForwardHost, resolver, menus, core, and shared target rules. Directory data,
Android and native method bodies are explicit JVM doubles. Unrelated senders are not installed.
"""
import argparse
import ast
import json
from pathlib import Path
import subprocess
from sns_menu_fixtures import extend

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--work', type=Path, required=True)
parser.add_argument("--sdk", type=Path, default=Path("/tmp/nice-wechat8080-sdk-final"))
args = parser.parse_args()
args.work.mkdir(parents=True, exist_ok=False)
meta = json.loads((args.sdk / 'validation.json').read_text())
source = ROOT / 'scripts/check_forward.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, (ast.FunctionDef, ast.If)):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
base = namespace['fixtures']
libs = ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar')))
for modern in (False, True):
    version = '8080' if modern else '8078'
    work = args.work / version
    platform, current, tests = (work / name for name in ('platform', 'current', 'tests'))
    for folder in (platform, current, tests):
        folder.mkdir(parents=True)
    values = extend(base, modern)
    paths = []
    for name, text in values.items():
        path = work / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    # Wallet fixture bodies dispatch through their existing helper even though wallet
    # features are not installed in this focused suite.
    paths += [ROOT / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java',
              ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
              ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java']
    cp = ':'.join(map(str, [tests, current, platform, meta['classes_dir'], Path('/tmp/join-json-20240303.jar'), *meta['dependencies']]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True)
    java = list((ROOT / 'core/src/main/java').rglob('*.java'))
    java += [P / name for name in ('SharedForwardTargets.java', 'SharedSnsTargets.java', 'SharedChatBindings.java',
                                  'platform/MessageStorage.java', 'host/versions/HostCapabilityManifest.java')]
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(current), *map(str, java)], check=True)
    names = ('ForwardHost.kt', 'ForwardTargets.kt', 'SnsContextMenuLocator.kt', 'SnsForwardMenus.kt',
             'SnsForwardContentResolver.kt', 'SnsForwardLocalMediaLocator.kt', 'SnsForwardNativeMediaLocator.kt')
    kotlin = [P / 'host/forward' / name for name in names]
    subprocess.run(['java', '-Xmx384m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                    '-Xplugin=/tmp/pl-kotlin-libs/kotlin-compose-compiler-plugin-embeddable-2.4.0.jar',
                    '-Xfriend-paths=' + meta['classes_dir'],
                    '-classpath', cp, '-d', str(current), *map(str, kotlin)], check=True)
    driver = (ROOT / 'scripts/fixtures/forward/ForwardChecks.java').read_text()
    # Reuse the owned Session, without starting unrelated coordinator/senders. This check
    # deliberately supplies all capabilities to reach the still-BLOCKED forward boundary.
    prefix = driver[:driver.index('    static void settings()')]
    prefix = prefix.replace('c.own(()->host.getCoordinator().close());host.getCoordinator().install();', '')
    profile = 'V8080_3220' if modern else 'V8078_3180'
    prefix = prefix.replace('registry.apply(values,3180)', 'registry.apply(values,new FeatureEnvironment(com.nice.mm.core.host.HostProfile.' + profile + ',Set.of(com.nice.mm.core.host.HostCapability.values())))')
    methods = driver[driver.index('    interface Action'):driver.index('    static com.tencent.mm.storage.e9 nativeText')]
    helper = work / 'ForwardChecks.java'
    helper.write_text(prefix + methods + '}')
    testpaths = [helper,
                 ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
                 ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java']
    # Only the dispatch helper is reused; its unrelated plugin/forward suites are not run.
    shared = (ROOT / 'scripts/fixtures/forward/ForwardSharedChecks.java').read_text()
    shared = shared[:shared.index('    static void semantics()')] + '}'
    path = work / 'ForwardSharedChecks.java'
    path.write_text(shared)
    testpaths.append(path)
    for name in ('ForwardOwnershipChecks', 'ForwardSnsMenuChecks', 'SnsFakeSharedChecks'):
        text = (ROOT / f'scripts/fixtures/forward/{name}.java').read_text()
        if modern:
            text = text.replace('pc5.da0', 'gd5.na0').replace('im.t6', 'lm.t6')
        if name == 'ForwardOwnershipChecks':
            text = text.replace('editor();fold();', 'fold();')
        path = work / (name + '.java')
        path.write_text(text)
        testpaths.append(path)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, testpaths)], check=True)
    for suite in ('ForwardSnsMenuChecks', 'ForwardOwnershipChecks', 'SnsFakeSharedChecks'):
        subprocess.run(['java', '-ea', '-Dnice.install.files=' + str(work / 'host-files'),
                        '-cp', cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=90)
    print(f'PASS {version} current SNS menu/media boundary and shared interaction lifecycle; no forward/fake feature admission', flush=True)
