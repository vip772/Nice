"""One whole-app SettingsModel SDK/Compose check; no javac/Gradle/APK/device operations.

Snapshot precisely the checked script's source/dependency discovery before and after
execution. A source or dependency drift is retained and reported, never a final pass.
This wrapper creates only new evidence files in its own previously unused directory.
"""
from pathlib import Path
from datetime import datetime
import hashlib
import json
import os
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
EVIDENCE = Path(__file__).resolve().parent
CACHE = Path('/root/.gradle/caches')
LIBS = Path('/tmp/pl-kotlin-libs')
SCRIPT = ROOT / 'scripts/check_payment_page_sdk.py'


def stamp():
    return datetime.now().astimezone().isoformat()


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def key(path):
    return str(path.relative_to(ROOT)) if path.is_relative_to(ROOT) else str(path)


def discover():
    # Keep these globs identical to the current read-only checker, including order.
    deps = []
    for group in ['androidx.lifecycle', 'androidx.annotation', 'androidx.savedstate', 'org.jetbrains.kotlinx', 'androidx.collection']:
        deps.extend((CACHE / 'modules-2/files-2.1' / group).glob('*/*/*/*.jar'))
    aars = list(Path('/tmp/nice-compose-deps').glob('*.aar'))
    deps.extend(CACHE.glob('9.7.0/transforms/*/transformed/*/jars/classes.jar'))
    deps.extend([Path('/usr/lib/android-sdk/platforms/android-36/android.jar'), Path('/tmp/nice-stage2/api102.jar'), LIBS / 'kotlin-stdlib-2.4.0.jar'])
    deps.extend(CACHE.glob('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/*/*/*.jar'))
    plugin = list(CACHE.glob('modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compose-compiler-plugin-embeddable/2.4.0/*/*.jar'))[0]
    java = [*list((ROOT / 'core/src/main/java').rglob('*.java')), *list((ROOT / 'runtime/src/main/java').rglob('*.java'))]
    kotlin = list((ROOT / 'runtime/src/main/java').rglob('*.kt'))
    app = list((ROOT / 'app/src/main/java').rglob('*.kt'))
    java.extend((ROOT / 'script-engine/src/main/java').rglob('*.java'))
    java.extend((ROOT / 'app/src/main/java').rglob('*.java'))
    compiler = list(LIBS.glob('*.jar'))
    paths = [SCRIPT, ROOT / 'app/build.gradle.kts', Path(__file__).resolve(), *java, *kotlin, *app, *deps, *aars, plugin, *compiler]
    missing = [key(path) for path in paths if not path.is_file()]
    if missing:
        raise FileNotFoundError(missing)
    hashes = {key(path): digest(path) for path in sorted(set(paths))}
    metadata = (ROOT / 'app/build.gradle.kts').read_text()
    version = re.search(r'versionName.*?([0-9]+[.][0-9]+[.][0-9]+)', metadata).group(1)
    version_code = re.search(r'versionCode.*?([0-9]+)', metadata).group(1)
    generated = 'package com.nice.mm;public final class BuildConfig {public static final String VERSION_NAME="' + version + '";public static final int VERSION_CODE=' + version_code + ';public static final String APPLICATION_ID="com.nice.mm";}'
    return {
        'time': stamp(),
        'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
        'sourceCounts': {'javaSymbols': len(java), 'runtimeKotlin': len(kotlin), 'appKotlin': len(app), 'productionTotal': len(java) + len(kotlin) + len(app)},
        'sourceOrder': [key(path) for path in [*kotlin, *app, *java]],
        'dependencyOrder': [key(path) for path in deps],
        'aarOrder': [key(path) for path in aars],
        'compilerOrder': [key(path) for path in compiler],
        'composePlugin': key(plugin),
        'generatedBuildConfigSha256': hashlib.sha256(generated.encode()).hexdigest(),
        'hashes': hashes,
    }


def save(name, value):
    with (EVIDENCE / name).open('x') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


def main():
    # These are source-level lifecycle guards, not Android/Compose execution tests.
    page = (ROOT / 'app/src/main/java/com/nice/mm/ui/CustomAvatarPage.kt').read_text()
    model = (ROOT / 'app/src/main/java/com/nice/mm/SettingsModel.kt').read_text()
    contact = (ROOT / 'app/src/main/java/com/nice/mm/ui/PaymentContactAvatar.kt').read_text()
    assert 'DisposableEffect(model, model.paymentContactsAccount, reference)' in page
    assert 'DisposableEffect(model, model.paymentContactsAccount, contact.id, contact.avatar)' in contact
    assert 'if (next.account != contactState.account) clearContactAvatars()' in model
    assert 'avatarGeneration++' in model and 'avatarWorker.queue.clear()' in model
    before = discover()
    save('inputs-before.json', before)
    command = [sys.executable, str(SCRIPT.relative_to(ROOT))]
    start = stamp()
    with (EVIDENCE / 'sdk-compose.log').open('x') as log:
        log.write('COMMAND ' + ' '.join(command) + '\nCWD ' + str(ROOT) + '\nSTART ' + start + '\n')
        log.write('PASS source-only preview lifecycle guard: shared account invalidation restarts custom preview effect. Not Android/Compose execution.\n')
        log.flush()
        result = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, env={**os.environ, 'PYTHONUNBUFFERED': '1'})
        log.write('\nEND ' + stamp() + '\nEXIT_CODE ' + str(result.returncode) + '\n')
    with (EVIDENCE / 'sdk-compose.rc').open('x') as stream:
        stream.write(str(result.returncode) + '\n')
    after = discover()
    save('inputs-after.json', after)
    changed = {name: {'before': before['hashes'].get(name), 'after': after['hashes'].get(name)} for name in sorted(set(before['hashes']) | set(after['hashes'])) if before['hashes'].get(name) != after['hashes'].get(name)}
    order_drift = [name for name in ['sourceOrder', 'dependencyOrder', 'aarOrder', 'compilerOrder', 'composePlugin', 'generatedBuildConfigSha256'] if before[name] != after[name]]
    diff_check = subprocess.run(['git', 'diff', '--check'], cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    with (EVIDENCE / 'diff-check.log').open('x') as stream:
        stream.write(diff_check.stdout + '\nEXIT_CODE ' + str(diff_check.returncode) + '\n')
    summary = {
        'command': command,
        'start': start,
        'end': stamp(),
        'compilerExitCode': result.returncode,
        'diffCheckExitCode': diff_check.returncode,
        'allInputsUnchanged': not changed and not order_drift,
        'changedInputs': changed,
        'orderedDiscoveryDrift': order_drift,
        'headBefore': before['head'],
        'headAfter': after['head'],
        'inputCount': len(before['hashes']),
        'sourceCounts': before['sourceCounts'],
        'inputsBeforeSha256': digest(EVIDENCE / 'inputs-before.json'),
        'inputsAfterSha256': digest(EVIDENCE / 'inputs-after.json'),
        'scope': 'whole real app Kotlin/SettingsModel plus runtime Kotlin compiled jointly with Compose plugin and SDK/API102; production Java supplied as type-resolution sources, NOT javac compilation; not Gradle/APK/Android/R8/ART/pixels/device notifications/performance',
        'sourceGuardScope': 'static source assertion only, not execution of Compose or account-switch rendering',
        'validForCurrentWorkingTree': result.returncode == 0 and not changed and not order_drift,
    }
    save('result.json', summary)
    print(json.dumps(summary, ensure_ascii=False, indent=2), flush=True)
    return result.returncode or (3 if changed or order_drift else diff_check.returncode)


if __name__ == '__main__':
    sys.exit(main())
