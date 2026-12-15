"""Focused 3180/3220 real group-history installer checks; reuse retained SDK dependencies.
Native and Android bodies are JVM fixtures, not ART/device acceptance.
"""
from pathlib import Path
import ast
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_group_member_history.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'run':
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
base = namespace['fixtures']
deps = namespace['deps']
sdk = Path(os.environ.get('NICE_GROUP_SDK', '/tmp/nice-wechat8080-sdk-final/runtime'))
assert (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), sdk
production = list((root / 'core/src/main/java').rglob('*.java'))
production += list((root / 'runtime/src/main/java/com/nice/mm/runtime/host/grouphistory').glob('*.java'))
production += list((root / 'runtime/src/main/java/com/nice/mm/runtime/features/grouphistory').glob('*.java'))
production += [root / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java']
checks = (root / 'scripts/fixtures/group-history/GroupMemberHistoryRuntimeChecks.java').read_text()
for modern in (False, True):
    fixtures = dict(base)
    code = checks
    if modern:
        fixtures['com/tencent/mm/ui/base/preference/Preference.java'] = fixtures[
            'com/tencent/mm/ui/base/preference/Preference.java'].replace('void J(', 'void H(').replace('void S(', 'void R(').replace('void P(', 'void N(')
        fixtures['com/tencent/mm/ui/base/preference/g0.java'] = fixtures[
            'com/tencent/mm/ui/base/preference/g0.java'].replace('.J(', '.H(').replace('.S(', '.R(')
        fixtures['com/tencent/mm/ui/chatting/ChattingUIFragment.java'] = fixtures[
            'com/tencent/mm/ui/chatting/ChattingUIFragment.java'].replace('void a1()', 'void Z0()')
        code = code.replace('getMethod("a1")', 'getMethod("Z0")').replace('anchor.J(', 'anchor.H(').replace('anchor.S(', 'anchor.R(')
        code = code.replace('registry.apply(values, 3180);', '''registry.apply(values,
                com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(
                com.nice.mm.core.host.HostProfile.V8080_3220));''')
        code = code.replace('behavior();coexistence();generationsAndSharing();failures();', 'behavior();failures();')
    with tempfile.TemporaryDirectory(prefix='nice-group-history-8080-') as temporary:
        work = Path(temporary)
        paths = []
        for name, text in fixtures.items():
            path = work / 'fixtures' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        test = work / 'checks/com/nice/mm/runtime/GroupMemberHistoryRuntimeChecks.java'
        test.parent.mkdir(parents=True, exist_ok=True)
        test.write_text(code)
        paths += [test, root / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
                  root / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java',
                  root / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java']
        cp = ':'.join(map(str, [work, sdk, *deps]))
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work),
                        *map(str, production), *map(str, paths)], check=True, cwd=work)
        subprocess.run(['java', '-Dnice.profile.files=' + str(work / 'files'),
                        '-cp', os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp,
                        'com.nice.mm.runtime.GroupMemberHistoryRuntimeChecks'], check=True, timeout=60, cwd=work)
        print('PASS', '3220 real published capability manifest' if modern else '3180 retained lifecycle/coexistence', flush=True)
