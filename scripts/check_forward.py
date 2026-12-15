"""Production forward SDK compile and JVM lifecycle/contract checks. No Gradle/APK/ART."""
import argparse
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
from forward_fixtures import extend as forward_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = forward_extend(swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))


def run(work, sdk_override=None):
    if sdk_override is None:
        sdk = work / 'sdk'
        if sdk.exists():
            shutil.rmtree(sdk)
        sdk.mkdir()
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                        *map(str, kotlin), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        print('PASS current production core/runtime/script SDK/API102 compile', flush=True)
    else:
        sdk = sdk_override.resolve()
        if not (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
            raise FileNotFoundError(f'completed production SDK missing RuntimeServices.class: {sdk}')
        cp = ':'.join(map(str, [sdk, *deps]))
        print(f'PASS reusing read-only production SDK: {sdk}', flush=True)
    if sdk_override is not None and work.resolve().is_relative_to(sdk):
        raise ValueError(f'forward work directory must not be inside the read-only SDK: {work} -> {sdk}')
    cp = ':'.join(map(str, [work, sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in (
        'CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java', 'BalanceCoexistenceChecks.java'))
    paths.extend(path for path in (root / 'scripts/fixtures/message').glob('*.java')
                 if path.name != 'ChatBinding8080Checks.java')
    paths.extend((root / 'scripts/fixtures/forward').glob('*.java'))
    paths.extend((root / 'scripts/fixtures/forward/im').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    for suite in ('ConversationAnalysisMenuChecks', 'SnsFakeSharedChecks', 'ChatBindingChecks', 'ForwardChecks',
                  'ForwardContactChecks', 'ForwardPickerChecks', 'ForwardVoiceChecks', 'ForwardFavoriteChecks',
                  'ForwardSnsMenuChecks', 'ForwardSnsEditorChecks', 'ForwardDownloadsChecks', 'ForwardSharedChecks',
                  'ForwardOwnershipChecks', 'ForwardCombinationChecks', 'ForwardShareFilesChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work / 'host-files'),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, help='Reuse a completed production SDK classes directory (read-only)')
    args = parser.parse_args()
    sdk_override = args.sdk or (Path(os.environ['NICE_FORWARD_SDK']) if os.environ.get('NICE_FORWARD_SDK') else None)
    if sdk_override is not None and not (sdk_override / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
        parser.error(f'--sdk/NICE_FORWARD_SDK must contain completed RuntimeServices.class: {sdk_override}')
    if os.environ.get('NICE_FORWARD_WORK'):
        work = Path(os.environ['NICE_FORWARD_WORK'])
        if sdk_override is not None:
            if work.resolve().is_relative_to(sdk_override.resolve()):
                parser.error(f'NICE_FORWARD_WORK must be separate from the read-only SDK: {work}')
            if work.exists() and any(work.iterdir()):
                parser.error(f'NICE_FORWARD_WORK must be fresh when reusing an SDK: {work}')
        work.mkdir(parents=True, exist_ok=True)
        run(work, sdk_override)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-forward-check-') as temporary:
            run(Path(temporary), sdk_override)
    print('PASS forward checks; Android/native bodies are fixtures, no device/performance acceptance')


if __name__ == '__main__':
    main()
