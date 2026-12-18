"""SDK/API102 compilation + real message installer/shared adapter/bridge JVM regression.
Android widgets, Binder transport and 3180 method bodies are explicit test boundaries.
No Gradle/APK/R8, ART/real messages or performance acceptance.
"""
import argparse
from pathlib import Path
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--production-revision', help='compile MessageDetailsRuntime.kt from an existing Git revision')
parser.add_argument('--expect-adapter-regression', action='store_true', help='require the position-getter regression to fail against that revision')
parser.add_argument('--skip-unavailable-host-dex', action='store_true', help='explicitly skip only missing frozen WeChat DEX hash inputs')
parser.add_argument('--skip-kxml-parser-smoke', action='store_true', help='explicitly skip MessageTypeLabels XML parser runtime smoke')
options = parser.parse_args()
if options.expect_adapter_regression and not options.production_revision:
    parser.error('--expect-adapter-regression requires --production-revision')
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
if options.skip_unavailable_host_dex:
    class SkipOnlyMissingDexHash(ast.NodeTransformer):
        expected_test = ast.dump(ast.parse(
            "dex.is_file() and hashlib.sha256(dex.read_bytes()).hexdigest() == entry['dex_sha256']",
            mode='eval').body)
        guarded_assertions = 0
        def visit_Constant(self, node):
            if node.value == 'PASS retained 3180 DEX hashes and exact 11-target selection':
                return ast.copy_location(ast.Constant('PASS retained 11-target inventory declarations; DEX hash skips are recorded above'), node)
            return node
        def visit_Assert(self, node):
            if ast.dump(node.test) != self.expected_test:
                return node
            self.guarded_assertions += 1
            replacement = ast.parse('''
if not dex.exists():
    print('SKIPPED unavailable frozen DEX input in balance fixture builder: '+str(dex), flush=True)
else:
    pass
''').body[0]
            # Keep the existing file/type/hash assertion verbatim for every present input.
            replacement.orelse = [node]
            return ast.copy_location(replacement, node)
    guard = SkipOnlyMissingDexHash()
    nodes = [guard.visit(node) for node in nodes]
    assert guard.guarded_assertions == 1, 'Balance DEX assertion changed; review the explicit missing-input guard'
    ast.fix_missing_locations(ast.Module(body=nodes, type_ignores=[]))
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
    print('EXPLICIT SKIP: only absent DEX hash files may be skipped; every available DEX is still SHA-256 checked.', flush=True)
    print('Inventory declarations remain asserted; missing DEX bytes are NOT verified.', flush=True)
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/message-details/host-3180-inventory.json').read_text())
access = json.loads((root / 'docs/evidence/message-details/host-message-access.json').read_text())
missing_host_dex = set()
def verify_host_dex(dex, digest):
    if options.skip_unavailable_host_dex and not dex.exists():
        missing_host_dex.add(str(dex))
    else:
        assert dex.is_file() and hashlib.sha256(dex.read_bytes()).hexdigest() == digest, dex
for item in access:
    verify_host_dex(Path(item['dex']), item['sha256'])
message = next(item for item in access if item['class'] == 'Lim/c8;')
for name, kind in [('field_msgId', 'J'), ('field_msgSvrId', 'J'), ('field_createTime', 'J'), ('field_type', 'I'), ('field_isSend', 'I'), ('field_content', 'Ljava/lang/String;'), ('field_talker', 'Ljava/lang/String;')]:
    assert (name, kind) in {(field['name'], field['type']) for field in message['fields']}
for dex, digest in {(item['dex'], item['sha256']) for item in inventory}:
    verify_host_dex(Path(dex), digest)
if missing_host_dex:
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
    print('SKIPPED WeChat 3180 DEX SHA-256 verification for missing inputs:', flush=True)
    for path in sorted(missing_host_dex): print('  '+path, flush=True)
    print('Available DEX inputs were still SHA-256 checked; do not report complete DEX verification.', flush=True)
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
contracts = {item['class']: {(method['name'], method['signature']) for method in item['methods']} for item in inventory}
expected = {
    'Lxl5/g;': ('h', '(Lvv5/s0;Lvv5/c;IIZLjava/util/List;)V'),
    'Lcom/tencent/mm/ui/chatting/adapter/k;': ('E0', '(Lvv5/s0;I)V'),
    'Lcom/tencent/mm/view/recyclerview/WxRecyclerAdapter;': ('F0', '(Lvv5/s0;ILjava/util/List;)V'),
    'Lcom/tencent/mm/plugin/record/ui/h0;': ('getView', '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;'),
}
for owner, method in expected.items():
    assert method in contracts[owner], (owner, method)
assert ('I', 'I') in {(f['name'], f['type']) for item in inventory if item['class'] == 'Lpc5/rq0;' for f in item['fields']}
print('PASS retained 3180 inventory signatures and runtime declarations; missing DEX boundaries reported above if applicable', flush=True)

xml = None
if options.skip_kxml_parser_smoke:
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
    print('EXPLICIT SKIP: KXML parser runtime smoke was not run.', flush=True)
    print('Production Kotlin compilation still uses the Android API XMLPull declarations; XML parser behavior is NOT verified.', flush=True)
    print('!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!', flush=True)
else:
    xml_candidates = sorted(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    assert xml_candidates, 'KXML 2.3.0 runtime is missing; parser smoke remains required unless --skip-kxml-parser-smoke is explicit'
    xml = xml_candidates[0]

def run(work):
    sdk = work / 'sdk'
    import shutil
    if sdk.exists(): shutil.rmtree(sdk)
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    kotlin_sources = list(kotlin)
    if options.production_revision:
        target = root / 'runtime/src/main/java/com/nice/mm/runtime/host/message/MessageDetailsRuntime.kt'
        relative = target.relative_to(root).as_posix()
        baseline = subprocess.run(['git', 'show', options.production_revision + ':' + relative],
                                  cwd=root, check=True, capture_output=True, text=True).stdout
        baseline_path = work / 'baseline' / target.name
        baseline_path.parent.mkdir(parents=True, exist_ok=True)
        baseline_path.write_text(baseline)
        kotlin_sources = [baseline_path if path.resolve() == target.resolve() else path for path in kotlin_sources]
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin_sources), str(root / 'scripts/fixtures/message/MessageTypeLabelsChecks.kt'),
                    *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    if not options.skip_kxml_parser_smoke:
        subprocess.run(['java', '-cp', ':'.join(map(str, [xml, sdk, *deps])),
                        'com.nice.mm.runtime.host.message.MessageTypeLabelsChecksKt'], check=True)
    cp = ':'.join(map(str, [work, sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java'))
    # check_message_details_8080.py compiles and runs the 3220 binding driver with qw5/nm5.
    paths.extend(path for path in (root / 'scripts/fixtures/message').glob('*.java')
                 if path.name != 'ChatBinding8080Checks.java')
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    runtime_cp = os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp
    for suite in ('ModificationBudgetChecks', 'ChatBindingChecks', 'MessageDetailsChecks', 'SystemTimeStyleChecks'):
        command = ['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
                   '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                   'com.nice.mm.runtime.' + suite]
        if options.expect_adapter_regression and suite == 'MessageDetailsChecks':
            result = subprocess.run(command, text=True, capture_output=True, timeout=60)
            output = result.stdout + result.stderr
            expected = 'Cached null position getter falls back to adapter data at 1'
            if result.returncode == 0 or expected not in output:
                raise AssertionError('Baseline must fail at the position-getter regression, not elsewhere:\n' + output)
            print('PASS baseline ' + options.production_revision + ' reproduces: ' + expected, flush=True)
            return
        subprocess.run(command, check=True, timeout=60)
    if options.expect_adapter_regression:
        raise AssertionError('The selected production revision unexpectedly passed the adapter regression')

if os.environ.get('NICE_MESSAGE_WORK'):
    work = Path(os.environ['NICE_MESSAGE_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-message-details-') as temporary:
        run(Path(temporary))
if options.expect_adapter_regression:
    print('PASS targeted baseline adapter regression detected; baseline message-details suite is NOT passing')
else:
    print('PASS production message-details lifecycle, shared hook and ephemeral bridge JVM suites; SKIPPED DEX/parser boundaries above still apply; no device acceptance')