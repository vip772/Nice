"""Notification config/media restore and restored-installer checks; explicit ABI doubles, no Gradle/APK."""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import re
import subprocess
import sys
import uuid

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]
PREFIXES = ('core/src/main/java/', 'runtime/src/main/java/', 'script-engine/src/main/java/')


def hashes(paths, relative_to=None):
    return {(p.relative_to(relative_to).as_posix() if relative_to else str(p)):
            hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2) + '\n')


def check_inputs():
    return [*ROOT.joinpath('scripts').glob('*.py'),
            *(p for p in ROOT.joinpath('scripts/fixtures').rglob('*')
              if p.is_file() and '__pycache__' not in p.parts and p.suffix != '.pyc'),
            ROOT / 'core/src/test/java/com/nice/mm/core/CustomNotificationSettingChecks.java']


def production_inputs():
    return [p for prefix in PREFIXES for p in ROOT.joinpath(prefix).rglob('*')
            if p.suffix in ('.java', '.kt')]


def check_save_paths(args):
    """Reuse one passing storage compile; execute unchanged model/page bodies, not Compose."""
    args.work.mkdir(parents=True, exist_ok=True)
    run = args.work / ('save-' + uuid.uuid4().hex[:10])
    run.mkdir()
    classes = run / 'classes'
    classes.mkdir()
    fixture = ROOT / 'scripts/fixtures/custom-notification-restore/NotificationSaveChecks.kt'
    model_path = ROOT / 'app/src/main/java/com/nice/mm/SettingsModel.kt'
    page_path = ROOT / 'app/src/main/java/com/nice/mm/ui/CustomNotificationPage.kt'
    receipt_path = args.save_classes.parent / 'result.json'
    before, commands, drift = {}, [], {}
    suppliers = {}
    failure = None

    def capture(label, supplier):
        suppliers[label] = supplier
        before[label] = supplier()

    def section(text, start, end):
        first = text.index(start)
        return text[first:text.index(end, first)]

    def unique(pattern, text):
        found = re.findall(pattern, text, flags=re.S)
        assert len(found) == 1, 'Save-path extraction must have one exact body: ' + pattern
        return found[0]

    def execute(command, label):
        log = run / (label + '.log')
        record = {'command': command, 'exitCode': None, 'log': str(log)}
        commands.append(record)
        write_json(run / 'commands.json', commands)
        with log.open('w') as output:
            completed = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=120)
        record['exitCode'] = completed.returncode
        write_json(run / 'commands.json', commands)
        if completed.returncode:
            print(log.read_text()[-12000:], flush=True)
            raise RuntimeError(label + ' failed; retained ' + str(log))

    print('Notification save evidence:', run, flush=True)
    try:
        capture('storageReceipt', lambda: hashes([receipt_path]))
        storage = json.loads(receipt_path.read_text())
        assert storage.get('status') == 'PASS' and Path(storage['classes']) == args.save_classes, 'Passing storage receipt required'
        actual = [ROOT / name for name in storage['productionInputs']]
        capture('storageProduction', lambda: hashes(actual, ROOT))
        assert before['storageProduction'] == storage['productionInputs'], 'Compiled storage production drift'
        capture('retainedStorageClasses', lambda: hashes(args.save_classes.rglob('*.class'), args.save_classes))
        capture('productionInputs', lambda: hashes([model_path, page_path], ROOT))
        capture('checkInputs', lambda: hashes([Path(__file__), fixture], ROOT))
        libs = Path('/tmp/pl-kotlin-libs')
        compiler = [libs / name for name in ('kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-stdlib-2.4.0.jar',
                    'kotlin-script-runtime-2.4.0.jar', 'kotlin-daemon-embeddable-2.4.0.jar',
                    'kotlin-reflect-1.6.10.jar', 'annotations-23.0.0.jar', 'kotlinx-coroutines-core-jvm-1.8.0.jar')]
        json_jar = Path('/tmp/join-json-20240303.jar')
        capture('dependencies', lambda: hashes([*compiler, json_jar]))
        model, page = model_path.read_text(), page_path.read_text()
        methods = section(model, '    private fun operate(', '    fun connectionFailed()')
        methods += section(model, '    fun saveCustomNotification(', '    fun importCustomAvatar(')
        page_methods = section(page, '    fun completedSave(', '    val kind = ')
        page_methods += section(page, '    fun commit(', '    Column(modifier.fillMaxSize())')
        finished = section(page, '    LaunchedEffect(model.busy, saveOrigin) {', '    fun completedSave(')
        finished = finished.split('{\n', 1)[1].rsplit('    }', 1)[0]
        toggle = unique(r'(save\(rules\.map \{ current ->.*?\}\) \{\})', page)
        delete = unique(r'(if \(!stale\) save\(rules\.filterNot \{ it\.talker\(\) in selected \}\) \{\n.*?baseline = null\n\s*\})', page)
        editor = section(page, '                    else -> NotificationRuleEditor(', '            editor != null && editingRoute != editor')
        editor_save = unique(r'save = \{\n(.*?)\n                        \},\n                        delete = ', editor)
        single_delete = unique(r'delete = if \(kind == null\) \(\{\n(.*?)\n                        \}\) else null', editor)
        # Extract the actual inline editor callbacks as well: a fresh model can be published
        # before Compose replaces the old lambda. Source-text wiring alone cannot test that gap.
        assert page.count('model.updateAll(') == 1 and 'model.updateAll(mapOf(S.ENABLED to it))' in page
        assert 'else saveRules(next, original) { navigate(CustomNotificationNavigation.RULES) }' in page
        assert 'saveRules(next.values.toList(), original)' in page
        assert 'save = { next, saved -> saveRules(next, saved = saved) }' in page
        assert 'val routeOwner = remember(route) { Any() }' in page
        assert 'if (latestRouteOwner === routeOwner) navigate(target)' in page
        generated = fixture.read_text()
        insertions = {'PRODUCTION_MODEL': methods, 'PRODUCTION_PAGE': page_methods,
                      'PRODUCTION_FINISHED_SAVE': finished, 'PRODUCTION_TOGGLE': toggle,
                      'PRODUCTION_DELETE': delete, 'PRODUCTION_EDITOR_SAVE': editor_save,
                      'PRODUCTION_SINGLE_DELETE': single_delete,
                      'PRODUCTION_DRAFT': section(page, 'private data class NotificationFlag(', 'private val notificationDraftSaver')}
        for marker, body in insertions.items():
            token = '/* ' + marker + ' */'
            assert generated.count(token) == 1, marker
            generated = generated.replace(token, body)
        source = run / 'NotificationSaveChecks.kt'
        source.write_text(generated)
        # Android's extension lookup is a tiny explicit double; import/validation/publication
        # and the delayed final compare still execute the unchanged production model/store.
        mime_source = run / 'MimeTypeMap.java'
        mime_source.write_text('package android.webkit; public final class MimeTypeMap {'
                               'private static final MimeTypeMap INSTANCE=new MimeTypeMap();'
                               'public static MimeTypeMap getSingleton(){return INSTANCE;}'
                               'public String getExtensionFromMimeType(String mime){return "ogg";}}')
        write_json(run / 'generated-inputs.json', hashes([source, mime_source], run))
        cp = ':'.join(map(str, [classes, args.save_classes, compiler[1], json_jar]))
        execute(['javac', '--release', '17', '-d', str(classes), str(mime_source)], 'save-android-double-compile')
        execute(['java', '-Xmx256m', '-cp', ':'.join(map(str, compiler)),
                 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                 '-classpath', cp, '-d', str(classes), str(source)], 'save-compile')
        execute(['java', '-ea', '-Xmx256m', '-Dnice.save.files=' + str(run / 'files'), '-cp', cp,
                 'NotificationSaveChecksKt'], 'save-paths')
        print((run / 'save-paths.log').read_text(), end='')
    except BaseException as error:
        failure = error
    finally:
        after = {}
        for label, supplier in suppliers.items():
            after[label] = supplier()
            changes = sorted(name for name in before[label].keys() | after[label].keys()
                             if before[label].get(name) != after[label].get(name))
            if changes:
                drift[label] = changes
        result = {'status': 'FAIL' if failure or drift else 'PASS', 'mode': 'save-paths', **before,
                  'drift': drift, 'commands': commands,
                  'scope': 'Unchanged current notification save/operate/draft and page callbacks with previously verified actual ConfigStore classes. '
                           'Queues/theme/host/Compose effect delivery and Android disk/AtomicFile/audio ABI are doubles; no SDK recompilation, rendering or device claim.'}
        if failure:
            result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
        write_json(run / 'inputs-before.json', before)
        write_json(run / 'inputs-after.json', after)
        write_json(run / 'result.json', result)
        write_json(args.work / 'latest-result.json', result)
        print('Notification save result:', result['status'], run / 'result.json', flush=True)
    if failure:
        raise failure
    assert not drift, 'Save inputs changed; no success accepted'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, help='Existing SDK classes; only unchanged bubble Kotlin is used for storage checks')
    parser.add_argument('--sdk-inputs', type=Path, help='Source hash manifest for the existing SDK classes')
    parser.add_argument('--runtime-classes', type=Path, help='PASS current check_custom_notification.py ABI classes; adds restored real-installer behavior')
    parser.add_argument('--settings-only', action='store_true', help='JDK-only rule/config/backup model checks, without any SDK')
    parser.add_argument('--focused-storage', action='store_true', help='Only rule model and notification storage boundaries; skip shared consumers and installer')
    parser.add_argument('--save-classes', type=Path, help='Existing PASS storage classes: only test current notification model/page saves; no SDK needed')
    parser.add_argument('--work', type=Path, required=True, help='Retain logs, generated fixtures, receipts and every failure')
    args = parser.parse_args()
    if args.save_classes:
        if args.settings_only or args.focused_storage or args.runtime_classes or args.sdk or args.sdk_inputs:
            parser.error('--save-classes is an independent focused check and cannot be combined with storage/SDK modes')
        check_save_paths(args)
        return
    if not args.settings_only and (args.sdk is None or args.sdk_inputs is None):
        parser.error('storage checks need both --sdk and --sdk-inputs')
    if args.settings_only and args.runtime_classes is not None:
        parser.error('--runtime-classes cannot be combined with --settings-only')
    if args.focused_storage and (args.settings_only or args.runtime_classes is not None):
        parser.error('--focused-storage cannot be combined with --settings-only or --runtime-classes')
    args.work.mkdir(parents=True, exist_ok=True)
    run = args.work / ('run-' + uuid.uuid4().hex[:10])
    run.mkdir()
    print('Notification restore evidence:', run, flush=True)
    before, after, commands, captures = {}, {}, [], {}
    failure = None
    mode = ('settings-only' if args.settings_only else 'focused-storage' if args.focused_storage
            else 'restored-installer' if args.runtime_classes else 'storage')
    fixture_root = ROOT / 'scripts/fixtures/custom-notification'
    storage_fixtures = ROOT / 'scripts/fixtures/custom-notification-restore'
    core = sorted(ROOT.joinpath('core/src/main/java').rglob('*.java'))
    settings = ROOT / 'core/src/test/java/com/nice/mm/core/CustomNotificationSettingChecks.java'
    classes = run / 'classes'
    classes.mkdir()

    def capture(label, supplier):
        captures[label] = supplier
        before[label] = supplier()

    def execute(command, label, timeout=120):
        log_path = run / (label + '.log')
        receipt = {'command': command, 'exitCode': None, 'status': 'RUNNING',
                   'timeoutSeconds': timeout, 'log': str(log_path)}
        commands.append(receipt)
        write_json(run / 'commands.json', commands)
        try:
            with log_path.open('w') as log:
                completed = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=timeout)
            receipt.update(exitCode=completed.returncode, status='PASS' if completed.returncode == 0 else 'FAIL')
        except subprocess.TimeoutExpired:
            receipt['status'] = 'TIMEOUT'
            raise
        except BaseException as error:
            receipt.update(status='ERROR', errorType=type(error).__name__)
            raise
        finally:
            write_json(run / 'commands.json', commands)
        if completed.returncode:
            print(log_path.read_text()[-16000:], flush=True)
            raise RuntimeError(f'{label} exit {completed.returncode}; retained {log_path}')

    try:
        if args.runtime_classes:
            capture('checkInputs', lambda: hashes(check_inputs(), ROOT))
            capture('productionInputs', lambda: hashes(production_inputs(), ROOT))
        else:
            local_checks = [Path(__file__), settings]
            local_production = [*core]
            if not args.settings_only:
                local_checks += [ROOT / 'scripts/check_payment_restore_runtime.py', ROOT / 'scripts/bubble_image_fixtures.py',
                                 fixture_root / 'NotificationRestoreChecks.java',
                                 ROOT / 'scripts/fixtures/restore/RestoreValidationChecks.java',
                                 ROOT / 'scripts/fixtures/bubble/restore/BubbleRestoreChecks.java',
                                 ROOT / 'scripts/fixtures/avatar_restore/AvatarRestoreChecks.java',
                                 ROOT / 'scripts/fixtures/avatar_restore/BitmapFactory.java',
                                  *storage_fixtures.glob('*.java')]
                local_production += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java']
                local_production += [ROOT / f'runtime/src/main/java/com/nice/mm/runtime/config/{name}.java' for name in
                                     ('ConfigStore', 'CustomAvatarMedia', 'PaymentMediaStore', 'PaymentBackupArchive', 'MemberTitleConfigProtocol')]
                local_production += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt',
                                     ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt']
            capture('checkInputs', lambda: hashes(local_checks, ROOT))
            capture('productionInputs', lambda: hashes(local_production, ROOT))
        execute(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(classes),
                 *map(str, [*core, settings])], 'settings-compile')
        execute(['java', '-ea', '-cp', str(classes), 'com.nice.mm.core.CustomNotificationSettingChecks',
                 *(['--model-only'] if args.focused_storage else [])], 'settings')
        if not args.settings_only:
            helper = ROOT / 'scripts/check_payment_restore_runtime.py'
            prefix = []
            for node in ast.parse(helper.read_text()).body:
                if isinstance(node, ast.With):
                    break
                prefix.append(node)
            namespace = {'__file__': str(helper)}
            exec(compile(ast.Module(body=prefix, type_ignores=[]), str(helper), 'exec'), namespace)
            fixtures = {name: text for name, text in namespace['fixtures'].items()
                        if name.startswith(('android/', 'com/nice/')) or name == 'RestoreChecks.java'}
            fixtures['android/util/AtomicFile.java'] = fixtures['android/util/AtomicFile.java'].replace(
                'public static volatile boolean fail;',
                'public static volatile boolean fail;public static volatile java.util.concurrent.CountDownLatch writeEntered,writeRelease;')
            fixtures['android/util/AtomicFile.java'] = fixtures['android/util/AtomicFile.java'].replace(
                'public FileOutputStream startWrite()throws IOException{',
                'public FileOutputStream startWrite()throws IOException{'
                'var entered=writeEntered;if(entered!=null){writeEntered=null;entered.countDown();'
                'try{if(!writeRelease.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new IOException("fixture write gate timeout");}'
                'catch(InterruptedException e){Thread.currentThread().interrupt();throw new java.io.InterruptedIOException("fixture write gate interrupted");}'
                'throw new IOException("fixture post-publication write refusal");}')
            # Restore owns separate doubles; do not mutate shared Android/notification fixture maps.
            for name in ('MediaExtractor', 'MediaFormat'):
                fixtures[f'android/media/{name}.java'] = (storage_fixtures / f'{name}.java').read_text()
            fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace(
                'public byte[] getByteArray(String k){return (byte[])values.get(k);}', '')
            fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace(
                'public void putByteArray(String k,byte[] v)',
                'public byte[] getByteArray(String k){return (byte[])values.get(k);}public void putByteArray(String k,byte[] v)')
            generated = []
            for name, text in fixtures.items():
                path = run / 'src' / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text)
                generated.append(path)
            write_json(run / 'generated-inputs.json', hashes(generated, run / 'src'))
            java = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java']
            java += [ROOT / f'runtime/src/main/java/com/nice/mm/runtime/config/{name}.java' for name in
                     ('ConfigStore', 'CustomAvatarMedia', 'PaymentMediaStore', 'PaymentBackupArchive', 'MemberTitleConfigProtocol')]
            retained = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt',
                        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt']
            capture('sdkInputManifest', lambda: hashes([args.sdk_inputs]))
            saved = json.loads(args.sdk_inputs.read_text())
            for path in retained:
                assert saved.get(path.relative_to(ROOT).as_posix()) == hashlib.sha256(path.read_bytes()).hexdigest(), \
                    'Cached Kotlin source drift: ' + str(path)
            kotlin_classes = [*args.sdk.joinpath('com/nice/mm/runtime/host/bubble').glob('MessageBubbleImage*.class'),
                              args.sdk / 'com/nice/mm/runtime/config/BubbleMediaValidation.class']
            assert len(kotlin_classes) > 1 and all(path.is_file() for path in kotlin_classes), 'Required SDK bubble Kotlin classes absent'
            capture('retainedSdkClasses', lambda: hashes(kotlin_classes, args.sdk))
            deps = [Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
                    Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar'), Path('/tmp/join-json-20240303.jar')]
            capture('dependencies', lambda: hashes(deps))
            cp = ':'.join(map(str, [classes, args.sdk, deps[2], deps[1], deps[0]]))
            regression = [fixture_root / 'NotificationRestoreChecks.java',
                          storage_fixtures / 'NotificationAttachmentBoundaryChecks.java',
                          ROOT / 'scripts/fixtures/restore/RestoreValidationChecks.java',
                          ROOT / 'scripts/fixtures/bubble/restore/BubbleRestoreChecks.java',
                          ROOT / 'scripts/fixtures/avatar_restore/AvatarRestoreChecks.java']
            execute(['javac', '--release', '17', '-cp', cp, '-d', str(classes),
                     *map(str, [*core, *java, *generated, *regression])], 'restore-compile')
            execute(['java', '-ea', '-Dnice.restore.files=' + str(run / 'files'), '-cp', cp,
                     'NotificationRestoreChecks'], 'restore')
            execute(['java', '-ea', '-Dnice.attachment.files=' + str(run / 'attachment-files'), '-cp', cp,
                     'NotificationAttachmentBoundaryChecks'], 'attachment-boundaries')
            # The shared ConfigStore/media changes affect existing attachment owners as well.
            if not args.focused_storage:
                for suite in ('RestoreValidationChecks', 'RestoreChecks', 'BubbleRestoreChecks', 'AvatarRestoreChecks'):
                    execute(['java', '-ea', '-Xmx256m', '-cp', cp, suite], suite, 120)
            if args.runtime_classes:
                runtime_result = args.runtime_classes.parent / 'result.json'
                capture('runtimeResult', lambda: hashes([runtime_result]))
                report = json.loads(runtime_result.read_text())
                assert report.get('status') == 'PASS', 'Restored-installer check requires a passing runtime receipt'
                assert report.get('productionInputs') == before['productionInputs'], 'Runtime ABI receipt production drift'
                manifest = {name: value for name, value in saved.items()
                            if name.startswith(PREFIXES) and name.endswith(('.java', '.kt'))}
                assert manifest == before['productionInputs'], 'Restored-installer needs current complete SDK inputs'
                capture('runtimeClasses', lambda: hashes(args.runtime_classes.rglob('*.class'), args.runtime_classes))
                capture('sdkClasses', lambda: hashes(args.sdk.rglob('*.class'), args.sdk))
                runtime_dependencies = [Path(name) for name in report['dependencies']]
                capture('runtimeDependencies', lambda: hashes(runtime_dependencies))
                assert before['runtimeDependencies'] == report['dependencies'], 'Restored-installer runtime dependency drift'
                runtime_cp = ':'.join(map(str, [run / 'installer-classes', args.runtime_classes,
                                              Path('/tmp/join-json-20240303.jar'), args.sdk, *runtime_dependencies]))
                (run / 'installer-classes').mkdir()
                execute(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(run / 'installer-classes'),
                         str(fixture_root / 'NotificationRestoredInstallerChecks.java')], 'restored-installer-compile')
                execute(['java', '-ea', '-Dnice.install.files=' + str(run / 'installer-files'),
                         '-Dnice.install.source=' + str(Path(__file__)), '-cp', runtime_cp,
                         'com.nice.mm.runtime.NotificationRestoredInstallerChecks',
                         str(run / 'files/restored-host-config.bin')], 'restored-installer', 120)
    except BaseException as error:
        failure = error
    finally:
        drift = {}
        for label, supplier in captures.items():
            try:
                after[label] = supplier()
                changes = sorted(name for name in before[label].keys() | after[label].keys()
                                 if before[label].get(name) != after[label].get(name))
                if changes:
                    drift[label] = changes
            except Exception as error:
                after[label] = {'snapshotError': type(error).__name__}
                drift[label] = ['Unable to verify final inputs']
        write_json(run / 'inputs-before.json', before)
        write_json(run / 'inputs-after.json', after)
        result = {'status': 'FAIL' if failure or drift else 'PASS', 'mode': mode, **before,
                  'drift': drift, 'commands': commands, 'classes': str(classes),
                  'scope': 'Current real rule/schema/codec and ConfigStore/media/archive. '
                           + ('Focused storage reuses unchanged SDK bubble Kotlin and skips metadata/task/shared-consumer suites. '
                              if args.focused_storage else 'Full storage reuses unchanged SDK bubble Kotlin and runs payment validation/bubble/avatar consumers. ') +
                           'Optional restored-installer executes real notification installer/registry/services using the exact restored public host snapshot. '
                           'Android disk/AtomicFile/SQLite/audio/notification/host ABI are explicit doubles. '
                           'No Android/R8, ART, OS delivery, actual ringtone decoding, pixels or long-term performance acceptance.'}
        if failure:
            result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
        write_json(run / 'result.json', result)
        write_json(args.work / 'latest-result.json', result)
    if failure:
        raise failure
    assert not drift, 'Inputs changed during checks; no acceptance; retained ' + str(run / 'result.json')
    for command in commands:
        if command['log'].endswith('-compile.log'):
            continue
        print(Path(command['log']).read_text(), end='')
    print('PASS frozen production/check/dependency/class inputs; receipt:', run / 'result.json', flush=True)


if __name__ == '__main__':
    main()
