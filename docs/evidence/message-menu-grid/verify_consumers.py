"""Reuse current full-SDK output for the affected native-menu consumers only.
Run from Nice: python3 docs/evidence/message-menu-grid/verify_consumers.py --sdk <classes>
No production recompilation, Gradle, APK, device operation or ART/UI acceptance.
"""
from pathlib import Path
import argparse
import ast
import os
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'scripts'))
sys.dont_write_bytecode = True


def prefix(path, stop):
    nodes = []
    for node in ast.parse(path.read_text()).body:
        if stop(node):
            break
        nodes.append(node)
    namespace = {'__file__': str(path)}
    exec(compile(ast.Module(body=nodes, type_ignores=[]), str(path), 'exec'), namespace)
    return namespace


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    args = parser.parse_args()
    assert (args.sdk / 'com/nice/mm/runtime/host/menugrid/MessageMenuGridRuntime.class').is_file()
    forward = prefix(ROOT / 'scripts/check_forward.py',
                     lambda node: isinstance(node, ast.FunctionDef) and node.name == 'run')
    floating = prefix(ROOT / 'scripts/check_immersive_first_chat.py',
                      lambda node: isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs')
    from floating_install_fixtures import extend as floating_extend
    from chat_record_fixtures import extend as chat_extend
    chat_fixtures = dict(forward['fixtures'])
    chat_fixtures.update(floating_extend(floating['fixtures']))
    chat_fixtures = chat_extend(chat_fixtures, ROOT)
    # Keep each family's established platform declarations. A floating-platform union
    # changes payment/gesture fixture contracts and is not a valid forward graph.
    groups = (
        ('forward', forward['fixtures'], (
            ('ConversationAnalysisMenuChecks', []), ('ChatBindingChecks', []),
            ('ForwardSharedChecks', []), ('ForwardOwnershipChecks', []),
            ('ForwardCombinationChecks', []))),
        ('chatrecord', chat_fixtures, (
            ('ChatRecordChecks', []), ('EditMessageRepairChecks', ['in-flight-close']))),
    )
    with tempfile.TemporaryDirectory(prefix='nice-menugrid-consumers-') as temporary:
        for group, fixtures, suites in groups:
            work = Path(temporary) / group
            paths = []
            for name, text in fixtures.items():
                target = work / 'sources' / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(text)
                paths.append(target)
            paths += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
                'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
            paths += [ROOT / 'scripts/fixtures/balance' / name for name in (
                'CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java', 'BalanceCoexistenceChecks.java')]
            for folder in ('message', 'forward', 'forward/im'):
                paths += sorted((ROOT / 'scripts/fixtures' / folder).glob('*.java'))
            if group == 'chatrecord':
                paths += [ROOT / 'scripts/fixtures/floating' / name for name in (
                    'FloatingInstallerChecks.java', 'FloatingNavigationOwner.java')]
                paths += [ROOT / 'scripts/fixtures/chatrecord' / name for name in (
                    'ChatRecordChecks.java', 'EditMessageRepairChecks.java')]
            cp = ':'.join(map(str, [work, args.sdk, *forward['deps']]))
            subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', work, *paths], check=True)
            alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
            alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
            xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
            runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
            for suite, arguments in suites:
                print('RUN ' + group + '/' + suite, flush=True)
                subprocess.run(['java', '-ea', '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                                '-Dnice.install.files=' + str(work / 'host-files'),
                                '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                                'com.nice.mm.runtime.' + suite, *arguments], check=True, timeout=150)
    print('PASS seven affected consumer suites using current production SDK classes; explicit host/platform doubles', flush=True)
    print('Grid-specific ordering and lifecycle are independently covered by the menugrid sharing/runtime suites; not ART/UI acceptance', flush=True)


if __name__ == '__main__':
    main()
