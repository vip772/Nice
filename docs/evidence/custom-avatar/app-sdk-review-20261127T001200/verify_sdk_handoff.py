"""Read-only re-verification of completed 09:25 SDK output; never invokes a compiler."""
from pathlib import Path
from datetime import datetime
import hashlib
import json
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
STAGE = HERE / 'foreground-20261127T0925'
WORK = Path('/tmp/nice-avatar-app-sdk-20261127T0925')
SDK = WORK / 'sdk'
OUTPUT = HERE / 'sdk-handoff-20261127T0930'


def digest(path):
    value = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            value.update(block)
    return value.hexdigest()


def save(name, data):
    with (OUTPUT / name).open('x') as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2, sort_keys=True)
        stream.write('\n')


def main():
    OUTPUT.mkdir(exist_ok=False)
    full = json.loads((STAGE / 'result.json').read_text())
    valid = json.loads((STAGE / 'verification.json').read_text())
    assert (HERE / 'foreground-20261127T0925.rc').read_text().strip() == '0'
    assert full['returncode'] == full['kotlin_returncode'] == full['java_returncode'] == 0
    assert full['content_target_verified'] and full['duplicate_classes'] == 0
    assert valid['validForCurrentWorkingTree'] and valid['allInputsUnchanged']
    before = json.loads((STAGE / 'all-inputs-before.json').read_text())
    after = json.loads((STAGE / 'all-inputs-after.json').read_text())
    assert before == after
    current = {name: digest(Path(name)) for name in before}
    assert before == current, 'Completed full-compile inputs drifted before handoff'
    relative = json.loads((STAGE / 'inputs.json').read_text())
    source_set = {str(p.relative_to(ROOT)) for module in ('core', 'runtime', 'script-engine', 'app')
                  for suffix in ('*.java', '*.kt') for p in (ROOT / module / 'src/main/java').rglob(suffix)}
    assert set(relative) == source_set and len(relative) == 797
    for name, checksum in relative.items():
        assert before[str(ROOT / name)] == checksum == digest(ROOT / name)
    save('797-sources-before.json', relative)
    save('797-sources-after.json', {name: digest(ROOT / name) for name in sorted(relative)})
    reuse = json.loads((WORK / 'sdk-inputs.json').read_text())
    expected_reuse = {name: checksum for name, checksum in relative.items()
                      if name.startswith(('core/', 'runtime/', 'script-engine/'))}
    assert reuse == expected_reuse and len(reuse) == 709
    save('sdk-inputs-copy.json', reuse)
    commands = json.loads((STAGE / 'commands.json').read_text())
    kotlin = [r['argv'] for r in commands if 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler' in r['argv']]
    javac = [r['argv'] for r in commands if Path(r['argv'][0]).name == 'javac']
    assert len(kotlin) == len(javac) == 1
    assert kotlin[0][kotlin[0].index('-d') + 1] == str(SDK)
    assert javac[0][javac[0].index('-d') + 1] == str(SDK)
    assert '-Xmx1024m' in kotlin[0] and any(a.startswith('-Xplugin=') for a in kotlin[0])
    dependencies = json.loads((STAGE / 'dependencies.json').read_text())
    for row in dependencies:
        path = Path('/tmp/nice-homebar-sdk-deps') / row['path']
        assert path.is_file() and digest(path) == row['sha256']
        if path.suffix == '.aar':
            with zipfile.ZipFile(path) as archive:
                if 'classes.jar' in archive.namelist():
                    extracted = SDK / (path.name + '.jar')
                    assert extracted.is_file() and digest(extracted) == hashlib.sha256(archive.read('classes.jar')).hexdigest()
    files = sorted(SDK.rglob('*.class'))
    assert files
    key_classes = ['com/nice/mm/ui/CustomAvatarPageKt.class', 'com/nice/mm/SettingsModel.class',
        'com/nice/mm/runtime/host/avatar/AvatarMenu.class',
        'com/nice/mm/runtime/host/avatar/AvatarImageOwner.class',
        'com/nice/mm/runtime/host/avatar/AvatarNotifications.class',
        'com/nice/mm/runtime/host/avatar/CustomAvatarRuntime.class',
        'com/nice/mm/runtime/features/avatar/CustomAvatarFeature.class',
        'com/nice/mm/runtime/config/CustomAvatarMedia.class',
        'com/nice/mm/runtime/config/ConfigStore.class',
        'com/nice/mm/core/feature/CustomFriendAvatarSettings.class',
        'com/nice/mm/host/homebar/ComposeHomeBar.class', 'bsh/Interpreter.class']
    for name in key_classes:
        assert (SDK / name).is_file(), name
    save('compiled-classes.json', {str(p.relative_to(SDK)): digest(p) for p in files})
    result = {'verifiedAt': datetime.now().astimezone().isoformat(),
        'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
        'kotlinExitCode': 0, 'javacExitCode': 0, 'wrapperExitCode': 0,
        'sourceCount': len(relative), 'sourceSetUnchanged': True,
        'allInputCount': len(before), 'allInputsUnchanged': before == after == current,
        'fullInputBeforeSha256': digest(STAGE / 'all-inputs-before.json'),
        'fullInputAfterSha256': digest(STAGE / 'all-inputs-after.json'),
        'sourceBeforeSha256': digest(OUTPUT / '797-sources-before.json'),
        'sourceAfterSha256': digest(OUTPUT / '797-sources-after.json'),
        'compiledClassCount': len(files), 'keyClasses': key_classes,
        'sdk': str(SDK), 'work': str(WORK), 'sdkInputs': str(WORK / 'sdk-inputs.json'),
        'sdkInputsSha256': digest(WORK / 'sdk-inputs.json'), 'runtimeReuseInputCount': len(reuse),
        'sdkJar': '/tmp/nice-android37-sdk/android.jar', 'api102Jar': '/tmp/nice-stage2/api102.jar',
        'sdkJarSha256': digest(Path('/tmp/nice-android37-sdk/android.jar')),
        'api102JarSha256': digest(Path('/tmp/nice-stage2/api102.jar')),
        'binaryDependencyCount': full['dependency_count'], 'dependencyLock': str(STAGE / 'dependencies.json'),
        'aarRequirements': str(STAGE / 'android-requirements.json'),
        'fullCommands': str(STAGE / 'commands.json'), 'contentTargetVerified': True,
        'duplicateClasses': 0, 'verifierSha256': digest(Path(__file__)),
        'newFullCompilesStartedByThisHandoff': 0,
        'scope': 'Completed real K2/Compose+javac with original AAR metadata/duplicate/content-target guards; independent read-only output/hash recheck. Not Gradle, AGP, APK, R8, ART, UI, notification delivery or performance acceptance.'}
    save('result.json', result)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
