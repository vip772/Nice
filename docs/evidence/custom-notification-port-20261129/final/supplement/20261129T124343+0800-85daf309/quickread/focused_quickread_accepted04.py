"""Execute the original chat-utility fixture/Java/suite AST against a verified existing SDK."""
from pathlib import Path
import ast
import copy
import datetime
import hashlib
import json
import os
import shutil
import subprocess as process
import sys
import types
import uuid

sys.dont_write_bytecode = True
ROOT = Path('/root/Nice')
BASE = Path('/tmp/nice-cn-resume-quickread-20261129')
SDK_ROOT = Path('/tmp/nice-cn-delivery-20261129/accepted-04')
SDK = SDK_ROOT / 'sdk'
SCRIPT = ROOT / 'scripts/check_chat_utilities.py'
PREFIXES = ('core/src/main/java/', 'runtime/src/main/java/', 'script-engine/src/main/java/')
RUN = BASE / ('run-' + uuid.uuid4().hex[:10])
RUN.mkdir(parents=True)
COMMANDS = []
BEFORE = {}
SUPPLIERS = {}
OBSERVED = {}
AUDITING = True
IN_AUDIT = False
GENERATED_CLASSES = None


def stamp():
    return datetime.datetime.now(datetime.timezone.utc).isoformat()


def digest(path):
    value = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            value.update(block)
    return value.hexdigest()


def hashes(paths, relative=None):
    return {(path.relative_to(relative).as_posix() if relative else str(path)): digest(path)
            for path in sorted(set(map(Path, paths)))}


def output(name, value):
    (RUN / name).write_text(json.dumps(value, indent=2) + '\n')


def capture(label, supplier):
    SUPPLIERS[label] = supplier
    BEFORE[label] = supplier()


def audit(event, args):
    global IN_AUDIT
    if not AUDITING or IN_AUDIT or event != 'open' or not isinstance(args[0], (str, bytes, os.PathLike)):
        return
    path = Path(os.fsdecode(args[0])).resolve()
    flags = args[2]
    if isinstance(flags, int) and flags & (os.O_WRONLY | os.O_RDWR | os.O_CREAT | os.O_TRUNC):
        return
    if not path.is_file() or not (path.is_relative_to(ROOT) or path.suffix == '.dex'):
        return
    IN_AUDIT = True
    try:
        prior = OBSERVED.setdefault(str(path), digest(path))
        assert prior == digest(path), 'Input changed during fixture extraction: ' + str(path)
    finally:
        IN_AUDIT = False


sys.addaudithook(audit)


class Commands:
    def run(self, command, **kwargs):
        global GENERATED_CLASSES
        command = list(map(str, command))
        assert 'K2JVMCompiler' not in ' '.join(command), 'Full Kotlin compilation is forbidden'
        label = 'fixture-javac' if command[0] == 'javac' else command[-1].rsplit('.', 1)[-1]
        if command[0] == 'javac':
            assert '-d' in command and command[command.index('-d') + 1] == str(RUN), 'Do not write the SDK'
            capture('compiledFixtureSources', lambda: hashes([Path(value) for value in command if value.endswith('.java')]))
            capture('generatedSources', lambda: hashes((RUN / 'fixtures').rglob('*.java'), RUN))
        elif GENERATED_CLASSES is None:
            GENERATED_CLASSES = hashes(RUN.rglob('*.class'), RUN)
            output('fixture-classes-before-suites.json', GENERATED_CLASSES)
        record = {'label': label, 'command': command, 'startedAt': stamp(), 'exitCode': None,
                  'status': 'RUNNING', 'log': str(RUN / (label + '.log'))}
        COMMANDS.append(record)
        output('commands.json', COMMANDS)
        check = kwargs.pop('check', False)
        try:
            with Path(record['log']).open('w') as log:
                completed = process.run(command, cwd=ROOT, stdout=log, stderr=process.STDOUT, **kwargs)
            record.update(exitCode=completed.returncode, status='PASS' if completed.returncode == 0 else 'FAIL')
            if check and completed.returncode:
                raise process.CalledProcessError(completed.returncode, command)
            return completed
        except process.TimeoutExpired:
            record['status'] = 'TIMEOUT'
            raise
        except BaseException as error:
            if record['status'] == 'RUNNING':
                record.update(status='ERROR', errorType=type(error).__name__)
            raise
        finally:
            record['finishedAt'] = stamp()
            output('commands.json', COMMANDS)
            print(label, record['status'], 'exit=' + str(record['exitCode']), flush=True)


failure = None
try:
    print('Focused chat-utility evidence:', RUN, flush=True)
    receipt = SDK_ROOT / 'sdk-report/result.json'
    verification = SDK_ROOT / 'verification-sdk.json'
    manifest = SDK_ROOT / 'sdk-report/inputs.json'
    assert SDK.is_dir()
    sdk_result = json.loads(receipt.read_text())
    assert sdk_result['returncode'] == sdk_result['kotlin_returncode'] == sdk_result['java_returncode'] == 0
    assert sdk_result['changed_inputs'] == []
    sdk_verification = json.loads(verification.read_text())
    assert sdk_verification['status'] == 'PASS' and sdk_verification['drift'] == []
    capture('sdkReceipts', lambda: hashes([receipt, verification, manifest, SDK_ROOT / 'sdk-report/dependencies.json']))
    expected = json.loads(manifest.read_text())
    capture('sdkProductionInputs', lambda: hashes([ROOT / name for name in expected], ROOT))
    assert BEFORE['sdkProductionInputs'] == expected, 'SDK/current production mismatch'
    capture('retainedSdkClasses', lambda: hashes(SDK.rglob('*.class'), SDK))
    assert BEFORE['retainedSdkClasses'], 'Existing SDK has no classes'
    capture('wrapper', lambda: hashes([Path(__file__)]))
    capture('toolchain', lambda: hashes([Path(sys.executable).resolve(), Path(shutil.which('java')).resolve(), Path(shutil.which('javac')).resolve()]))

    # Load every local generator directly from current .py source, avoiding stale pyc provenance.
    module_names = ('balance_coexistence_fixtures', 'profile_extension_fixtures', 'message_details_fixtures',
                    'swipe_quote_fixtures', 'forward_fixtures', 'custom_balance_fixtures',
                    'payment_transfer_installation_fixtures', 'chat_utility_fixtures')
    for name in module_names:
        path = ROOT / 'scripts' / (name + '.py')
        module = types.ModuleType(name)
        module.__file__ = str(path)
        sys.modules[name] = module
        exec(compile(path.read_text(), str(path), 'exec'), module.__dict__)
    tree = ast.parse(SCRIPT.read_text())
    function = next(node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name == 'run')
    original = copy.deepcopy(function)
    namespace = {'__file__': str(SCRIPT)}
    index = tree.body.index(function)
    exec(compile(ast.Module(body=tree.body[:index], type_ignores=[]), str(SCRIPT), 'exec'), namespace)
    selected = set(namespace['java']) | set(namespace['kotlin'])
    matched = {ROOT / name for name in expected if name.startswith(PREFIXES)}
    assert selected == matched, 'Original runtime/core/script source set differs from SDK manifest'
    output('production-set.json', {'count': len(selected), 'exactSdkSetMatch': True, 'sdkInputCount': len(expected)})
    dependencies = set(namespace['deps']) | {Path('/tmp/join-json-20240303.jar')}
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    dependencies.add(xml)
    capture('runtimeCompileDependencies', lambda: hashes(dependencies))
    capture('originalCompilerLibrariesNotExecuted', lambda: hashes(namespace['libs'].glob('*.jar')))

    # Preserve the complete original fixture generation, javac, binary alias and both suite calls.
    removed = []
    kept = []
    for node in function.body:
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call) and isinstance(node.value.func, ast.Attribute) and node.value.func.attr == 'run' and node.lineno < 28:
            removed.append(node)
        else:
            kept.append(node)
    assert [node.lineno for node in removed] == [24, 27], 'Unexpected original production compiler steps'
    original_kept = [node for node in original.body if node.lineno not in (24, 27)]
    assert [ast.dump(node, include_attributes=True) for node in kept[1:]] == [ast.dump(node, include_attributes=True) for node in original_kept[1:]], 'Original fixture/suite AST changed'
    assert isinstance(kept[0], ast.Assign) and kept[0].targets[0].id == 'sdk'
    kept[0].value = ast.Name(id='cached_sdk', ctx=ast.Load())
    function.body = kept
    ast.fix_missing_locations(function)
    namespace.update(cached_sdk=SDK, subprocess=Commands())
    output('ast-transform.json', {'originalScript': str(SCRIPT), 'removedProductionCompilerLines': [node.lineno for node in removed],
                                'sdkDirectory': str(SDK), 'otherNodesUnchanged': True,
                                'suites': ['ChatUtilityRuntimeChecks', 'ChatLogRepairChecks'], 'fixtureAbiChanges': []})
    (RUN / 'focused-original-run.py').write_text(ast.unparse(function) + '\n')
    capture('focusedRunAst', lambda: hashes([RUN / 'focused-original-run.py']))
    exec(compile(ast.Module(body=[function], type_ignores=[]), str(SCRIPT), 'exec'), namespace)
    namespace['run'](RUN)
    assert len(COMMANDS) == 3 and [item['label'] for item in COMMANDS] == ['fixture-javac', 'ChatUtilityRuntimeChecks', 'ChatLogRepairChecks']
    assert all(item['exitCode'] == 0 for item in COMMANDS)
except BaseException as error:
    failure = error
finally:
    AUDITING = False
    after, drift = {}, {}
    for label, supplier in SUPPLIERS.items():
        try:
            after[label] = supplier()
            changes = sorted(name for name in BEFORE[label].keys() | after[label].keys() if BEFORE[label].get(name) != after[label].get(name))
            if changes:
                drift[label] = changes
        except BaseException as error:
            after[label] = {'errorType': type(error).__name__}
            drift[label] = ['Could not verify inputs']
    observed_after = hashes(map(Path, OBSERVED))
    if observed_after != OBSERVED:
        drift['observedReadInputs'] = [name for name in OBSERVED.keys() | observed_after.keys() if OBSERVED.get(name) != observed_after.get(name)]
    BEFORE['observedReadInputs'] = OBSERVED
    after['observedReadInputs'] = observed_after
    fixture_after = hashes(RUN.rglob('*.class'), RUN)
    if GENERATED_CLASSES is not None:
        BEFORE['fixtureClasses'] = GENERATED_CLASSES
        after['fixtureClasses'] = fixture_after
        if GENERATED_CLASSES != fixture_after:
            drift['fixtureClasses'] = ['Compiled fixture classes changed during suites']
    output('inputs-before.json', BEFORE)
    output('inputs-after.json', after)
    result = {'status': 'FAIL' if failure or drift else 'PASS', 'mode': 'focused-chat-utilities-reused-sdk',
              'finishedAt': stamp(), 'commands': COMMANDS, 'drift': drift,
              'inputCounts': {key: len(value) for key, value in BEFORE.items()},
              'sourceSet': str(RUN / 'production-set.json'), 'astTransform': str(RUN / 'ast-transform.json'),
              'inputsBefore': str(RUN / 'inputs-before.json'), 'inputsAfter': str(RUN / 'inputs-after.json'),
              'sdk': str(SDK), 'sdkInputs': str(SDK_ROOT / 'sdk-report/inputs.json'),
              'scope': 'Unchanged original chat-utility fixture generation/javac/alias and both complete suites against source-verified PASS SDK classes. No K2, production recompilation, Gradle/APK, ART, native OS/WeChat or device acceptance. Explicit original platform/host/HostDirectory fixtures retained.'}
    if failure:
        result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
    output('result.json', result)
    (BASE / 'latest-result.json').write_text(json.dumps(result, indent=2) + '\n')
    print('Focused chat-utility result:', result['status'], RUN / 'result.json', flush=True)
if failure:
    raise failure
assert not drift, drift
for item in COMMANDS:
    if item['label'] != 'fixture-javac':
        print(Path(item['log']).read_text(), end='')
