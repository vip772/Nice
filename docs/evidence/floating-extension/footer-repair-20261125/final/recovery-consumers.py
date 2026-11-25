"""Exercise existing direct lifecycle consumers against the supplied freshly compiled production SDK.
Fixture construction and driver sets match their maintained check scripts; only SDK rebuild is shared.
"""
from pathlib import Path
import argparse
import ast
import importlib.util
import os
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'scripts'))
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True)
a = parser.parse_args()
assert (a.sdk / 'com/nice/mm/runtime/HostRuntime.class').is_file()


def prefix(path, stop):
    body = []
    for node in ast.parse(path.read_text()).body:
        if isinstance(node, stop):
            break
        body.append(node)
    ns = {'__file__': str(path)}
    exec(compile(ast.Module(body, type_ignores=[]), str(path), 'exec'), ns)
    return ns


def compile_sources(cp, out, sources):
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(out), *map(str, sources)], check=True)


def materialize(out, fixture):
    paths = []
    for name, text in fixture.items():
        path = out / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    return paths


# Match check_chat_utilities.py's pre-run setup, never run its SDK rebuild.
ns = prefix(ROOT / 'scripts/check_chat_utilities.py', ast.FunctionDef)
with tempfile.TemporaryDirectory(prefix='nice-footer-chat-consumer-') as directory:
    out = Path(directory)
    cp = ':'.join(map(str, [out, a.sdk, *ns['deps']]))
    paths = materialize(out, ns['fixtures'])
    paths += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name
              for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    for folder in ('balance', 'message', 'forward', 'chatutilities'):
        paths += list((ROOT / 'scripts/fixtures' / folder).glob('*.java'))
    paths += list((ROOT / 'scripts/fixtures/forward/im').glob('*.java'))
    compile_sources(cp, out, paths)
    alias = out / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = f'{xml}:/tmp/join-json-20240303.jar:{cp}'
    for suite in ('ChatUtilityRuntimeChecks', 'ChatLogRepairChecks'):
        subprocess.run(['java', '-ea', '-Dnice.install.source=' + str(ns['ns']['source']),
                        '-Dnice.install.files=' + str(out / 'host-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=100)

# Match the existing SNS fixture and runtime-test setup; only the direct startup suite is run.
ns = prefix(ROOT / 'scripts/check_sns_recall.py', ast.FunctionDef)
with tempfile.TemporaryDirectory(prefix='nice-footer-sns-consumer-') as directory:
    out = Path(directory)
    tests, install = out / 'tests', out / 'install'
    tests.mkdir(); install.mkdir()
    cp = ':'.join(map(str, [a.sdk, *ns['deps']]))
    paths = [p for p in (ROOT / 'runtime/src/test/java').rglob('*.java')
             if p.parent.name != 'plugin' and p.name not in ('TransferInstallationBudgetChecks.java',
                 'PaymentInstallationBudgetChecks.java', 'PluginServiceChecks.java', 'PluginHostChecks.java')]
    compile_sources(cp, tests, paths)
    runtime_cp = ':'.join(map(str, [tests, Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'))])) + ':' + cp
    spec = importlib.util.spec_from_file_location('footer_sns_fixtures', ROOT / 'scripts/fixtures/sns/install_fixtures.py')
    fixtures = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fixtures)
    paths = materialize(install, fixtures.extend(ROOT)) + list((ROOT / 'scripts/fixtures/sns').glob('*.java'))
    compile_sources(runtime_cp, install, paths)
    subprocess.run(['java', '-ea', '-cp', str(install) + ':' + runtime_cp,
                    'com.nice.mm.runtime.SnsStartupChecks'], check=True, timeout=120)
print('PASS existing ChatLogRepair/ChatUtility and SNS startup direct lifecycle consumers; shared frozen production SDK, explicit JVM host/platform bodies', flush=True)
