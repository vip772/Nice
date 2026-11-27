"""Real avatar installer, FeatureRegistry/RuntimeServices and JVM ABI doubles; no Gradle/APK/device acceptance."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile
from avatar_runtime_fixtures import build, production_inputs

ROOT = Path(__file__).resolve().parents[1]


def hashes(paths):
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}


def validation_inputs():
    # Include fixture producers and their imported helper scripts, not only the final Java suite.
    return [*ROOT.joinpath('scripts').glob('*.py'),
            *(p for p in ROOT.joinpath('scripts/fixtures').rglob('*')
              if p.is_file() and p.suffix in {'.java', '.kt', '.py'})]


def run(work, reuse=False, compile_only=False):
    work.mkdir(parents=True, exist_ok=True)
    namespace = production_inputs()
    java, kotlin, libs, deps = (namespace[n] for n in ('java', 'kotlin', 'libs', 'deps'))
    production = [*java, *kotlin]
    before = hashes(production)
    check_before = hashes(validation_inputs())
    dependency_paths = [*deps, *libs.glob('*.jar'), Path('/tmp/join-json-20240303.jar')]
    dependency_hashes = {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(dependency_paths))}
    sdk = work / 'sdk'
    sdk.mkdir(exist_ok=True)
    manifest = work / 'sdk-inputs.json'
    if reuse:
        saved = json.loads(manifest.read_text())
        changed = {name for name in set(saved) | set(before) if saved.get(name) != before.get(name)}
        if changed:
            prefixes = ('runtime/src/main/java/com/nice/mm/runtime/host/avatar/',
                        'runtime/src/main/java/com/nice/mm/runtime/features/avatar/')
            assert all(name.startswith(prefixes) and name.endswith('.kt') for name in changed), \
                'Non-avatar SDK inputs changed; rerun without --reuse-sdk: ' + ', '.join(sorted(changed))
            sources = [p for p in kotlin if p.relative_to(ROOT).as_posix().startswith(prefixes)]
            cp = ':'.join(map(str, [sdk, *deps]))
            subprocess.run(['java', '-Xmx384m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                            '-jvm-target', '17', '-Xfriend-paths=' + str(sdk), '-classpath', cp,
                            '-d', str(sdk), *map(str, sources)], check=True)
            assert before == hashes(production), 'Production changed during avatar recompilation'
            manifest.write_text(json.dumps(before, indent=2) + '\n')
            print('PASS recompiled current avatar sources; every other production SDK input hash unchanged', flush=True)
    else:
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                        *map(str, kotlin), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        assert before == hashes(production), 'Production changed during compilation; retained output is NOT current evidence'
        manifest.write_text(json.dumps(before, indent=2) + '\n')
        print('PASS full current production SDK/API102 compilation; frozen input hashes recorded', flush=True)
    if compile_only:
        return
    output = Path(tempfile.mkdtemp(prefix='avatar-run-', dir=work))
    paths = []
    for name, text in build(namespace['fixtures']).items():
        path = output / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths += sorted((ROOT / 'scripts/fixtures/avatar').rglob('*.java'))
    cp = ':'.join(map(str, [output, sdk, *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(output), *map(str, paths)], check=True)
    runtime_cp = ':'.join(map(str, [output, Path('/tmp/join-json-20240303.jar'), sdk, *deps]))
    subprocess.run(['java', '-ea', '-Dnice.install.files=' + str(output / 'files'),
                    '-Dnice.install.source=' + str(__file__), '-cp', runtime_cp,
                    'com.nice.mm.runtime.CustomAvatarChecks'], check=True, timeout=180)
    assert before == hashes(production), 'Production changed during JVM checks; rerun against current sources'
    assert check_before == hashes(validation_inputs()), 'Validation scripts/fixtures changed during checks'
    assert dependency_hashes == {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(dependency_paths))}, 'SDK/compiler dependencies changed during checks'
    result = {'productionInputs': before, 'checkInputs': check_before, 'dependencies': dependency_hashes,
        'classes': str(output),
        'scope': 'actual production installer/registry/services/owners; Android bitmaps/widgets/notification transport/native Hook chain are JVM doubles; no ART/pixels/delivery/performance'}
    (output / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
    (work / 'avatar-result.json').write_text(json.dumps(result, indent=2) + '\n')
    print('PASS production avatar JVM regressions; no source drift; platform/device acceptance remains pending', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, help='Retain current compile and test evidence')
    parser.add_argument('--reuse-sdk', type=Path, help='Require exact same-source SDK input hash manifest')
    parser.add_argument('--compile-only', action='store_true')
    args = parser.parse_args()
    if args.reuse_sdk:
        run(args.reuse_sdk, True, args.compile_only)
    elif args.work:
        run(args.work, False, args.compile_only)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-avatar-') as temporary:
            run(Path(temporary), False, args.compile_only)
