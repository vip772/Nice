"""Production SDK/API102 compile and swipe/related-feature JVM regressions.
NICE_SWIPE_SDK + NICE_SWIPE_INPUTS reuse a completed same-source check_home_bar_ui.py
SDK and its inputs.json/result.json receipts; only extra Kotlin/Java fixtures compile
into a fresh overlay. Without both variables the full production compile stays enabled.
NICE_SWIPE_WORK retains output outside the reused SDK.
Android scheduling/views, host records and native hooks are explicit fixtures. No APK/ART acceptance.
"""
from pathlib import Path
import ast
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from swipe_quote_fixtures import extend as swipe_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/swipe-quote/host-3180-inventory.json').read_text())
for dex, digest in {(item['dex'], item['sha256']) for item in inventory}:
    assert hashlib.sha256(Path(dex).read_bytes()).hexdigest() == digest
contracts = {item['class']: {(m['name'], m['signature']) for m in item['methods']} for item in inventory}
expected = {
    'Lcom/tencent/mm/ui/chatting/adapter/k;': [('E0', '(Lvv5/s0;I)V')],
    'Landroidx/recyclerview/widget/RecyclerView;': [('onInterceptTouchEvent', '(Landroid/view/MotionEvent;)Z'), ('onTouchEvent', '(Landroid/view/MotionEvent;)Z')],
    'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;': [('onAttachedToWindow', '()V'), ('onDetachedFromWindow', '()V'), ('V1', '(Ljava/lang/String;JLp95/i;)V')],
    'Lcom/tencent/mm/ui/transmit/MsgRetransmitUI;': [('i7', '(Ljava/lang/String;)V')],
    'Lcom/tencent/mm/ui/chatting/ChattingUIFragment;': [('a1', '()V'), ('c1', '()V')],
    'Lcom/tencent/mm/storage/f9;': [('O3', '(Ljava/lang/String;J)Lcom/tencent/mm/storage/e9;'), ('Za', '(Ljava/lang/String;)Ljava/lang/String;')],
    'Lv61/d1;': [('h', '(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;'), ('u', '(Ljava/lang/String;IILcom/tencent/mm/storage/e9;Ljava/lang/String;)Z'), ('b', '(Ljava/lang/String;)Z'), ('k', '(Ljava/lang/String;)Lv61/c1;')],
    'Lpv/p0;': [('ej', '(Lou5/x;Ljava/lang/String;Z)Ljava/lang/String;')],
    'Ll51/l0;': [('C2', '(Lcom/tencent/mm/storage/e9;)Ljava/lang/String;')],
    'Lwb0/b;': [('tj', '(Ljava/lang/String;Z)Ljava/lang/String;')],
    'Lqi0/d;': [('kj', '(Ljava/lang/String;)Ljava/lang/String;')],
}
for owner, signatures in expected.items():
    for signature in signatures:
        assert signature in contracts[owner], (owner, signature)
print('PASS retained 3180 DEX digests and exact gesture/chat/message/media declarations', flush=True)

def production_hashes():
    paths = [path for module in ('core', 'runtime', 'script-engine', 'app')
             for suffix in ('*.java', '*.kt')
             for path in (root / module / 'src/main/java').rglob(suffix)]
    return {str(path.relative_to(root)): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in sorted(paths)}


def verified_sdk_inputs(sdk, inputs):
    if not (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
        raise ValueError('NICE_SWIPE_SDK is missing compiled RuntimeServices: ' + str(sdk))
    saved = json.loads(inputs.read_text())
    result = json.loads(inputs.with_name('result.json').read_text())
    if (result.get('returncode') != 0 or result.get('kotlin_returncode') != 0 or
            result.get('java_returncode') != 0 or result.get('changed_inputs') != [] or
            result.get('input_count') != len(saved)):
        raise ValueError('NICE_SWIPE_INPUTS requires a completed passing SDK compile/result.json')
    current = production_hashes()
    changed = sorted(name for name in set(saved) | set(current) if saved.get(name) != current.get(name))
    if changed:
        raise ValueError('SDK production inputs changed; compile current sources: ' + ', '.join(changed))
    return current


def run(work):
    extra = sorted((root / 'scripts/fixtures/swipe').glob('*.kt'))
    required = [root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    required.extend(root / 'scripts/fixtures/balance' / name for name in (
        'CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java'))
    required.extend(root / 'scripts/fixtures/message' / name for name in (
        'ChatBindingChecks.java', 'MessageDetailsChecks.java'))
    required.append(root / 'scripts/fixtures/swipe/SwipeQuoteChecks.java')
    missing = [str(path.relative_to(root)) for path in required if not path.is_file()]
    if missing:
        raise ValueError('Required swipe extra/check sources missing: ' + ', '.join(missing))
    print(f'PASS required swipe/check sources present; {len(extra)} extra Kotlin sources', flush=True)
    sdk_env, inputs_env = os.environ.get('NICE_SWIPE_SDK'), os.environ.get('NICE_SWIPE_INPUTS')
    if bool(sdk_env) != bool(inputs_env):
        raise ValueError('Set NICE_SWIPE_SDK and its matching NICE_SWIPE_INPUTS together')
    if sdk_env:
        sdk, inputs = Path(sdk_env).resolve(), Path(inputs_env).resolve()
        if work.resolve().is_relative_to(sdk):
            raise ValueError('NICE_SWIPE_WORK must be outside the read-only NICE_SWIPE_SDK')
        before = verified_sdk_inputs(sdk, inputs)
        work.mkdir(parents=True, exist_ok=True)
        output = Path(tempfile.mkdtemp(prefix='overlay-', dir=work))
        cp = ':'.join(map(str, [output, sdk, *deps]))
        if extra:
            subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                            '-jvm-target', '17', '-Xfriend-paths=' + str(sdk), '-classpath', cp,
                            '-d', str(output), *map(str, extra)], check=True)
        print(f'PASS reused completed SDK with {len(before)} matching production inputs; '
              f'no production recompilation; independent fixture output: {output}', flush=True)
    else:
        work.mkdir(parents=True, exist_ok=True)
        sdk = work / 'sdk'
        if sdk.resolve() != work.resolve() / 'sdk':
            raise ValueError('Refusing to replace an SDK path outside the work directory')
        if sdk.exists(): shutil.rmtree(sdk)
        sdk.mkdir()
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                        *map(str, kotlin), *map(str, extra), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        output = work
        cp = ':'.join(map(str, [output, sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        path = output / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java'))
    # The 3220 driver uses nm5/qw5 from check_message_details_8080.py, not this 3180 graph.
    paths.extend(path for path in (root / 'scripts/fixtures/message').glob('*.java')
                 if path.name != 'ChatBinding8080Checks.java')
    paths.extend((root / 'scripts/fixtures/swipe').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(output), *map(str, paths)], check=True)
    alias = output / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    for suite in ('ModificationBudgetChecks', 'ChatBindingChecks', 'MessageDetailsChecks', 'SwipeQuoteChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(output),
                        '-Dnice.profile.files=' + str(output / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)
    if sdk_env:
        if before != production_hashes():
            raise ValueError('Production sources changed during SDK-reuse checks; rerun against current sources')
        (output / 'sdk-reuse.json').write_text(json.dumps({
            'sdk': str(sdk), 'production_inputs': str(inputs), 'input_count': len(before),
            'extra_kotlin': [str(path.relative_to(root)) for path in extra],
            'overlay': str(output), 'production_recompiled': False, 'sdk_written': False,
            'changed_inputs': [], 'scope': 'Same-source completed SDK; only extra checks/fixtures compiled; JVM host/platform boundaries'
        }, indent=2) + '\n')


if __name__ == '__main__':
    if os.environ.get('NICE_SWIPE_WORK'):
        work = Path(os.environ['NICE_SWIPE_WORK'])
        run(work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-swipe-quote-') as temporary:
            run(Path(temporary))
    print('PASS production swipe and shared owners; explicit JVM host/platform boundaries; no device/performance acceptance')
