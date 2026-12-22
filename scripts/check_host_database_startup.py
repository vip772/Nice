"""Targeted JVM regressions for real directory/registry/controller/capabilities/recovery/runtime.

Only Android, host fields, services and business installers are explicit fixtures.
Cold config baseline: --suite configuration --source-ref af59d41 (expected behavior failure).
No Gradle, SDK/Compose rebuild, APK or device. Handler.advance drives virtual time.
Run: PATH=/usr/lib/jvm/java-17-openjdk/bin:$PATH python3 scripts/check_host_database_startup.py
Baseline: same command with --source-ref 1743daa (expected behavioral assertion failure).
"""
import argparse
import ast
import hashlib
from pathlib import Path
import subprocess
import tempfile


def literal_fixtures(path):
    tree = ast.parse(path.read_text())
    for node in tree.body:
        if isinstance(node, ast.Assign) and isinstance(node.value, ast.Dict) and any(isinstance(t, ast.Name) and t.id == 'fixtures' for t in node.targets):
            return ast.literal_eval(node.value)
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call):
            call = node.value
            if isinstance(call.func, ast.Attribute) and isinstance(call.func.value, ast.Name):
                if call.func.value.id == 'fixtures' and call.func.attr == 'update':
                    return ast.literal_eval(call.args[0])
    raise RuntimeError(f'Fixture dictionary not found: {path}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-ref', help='read production sources from this Git ref, without checkout')
    parser.add_argument('--suite', choices=('all', 'database', 'configuration'), default='all')
    parser.add_argument('--rounds', type=int, default=20, help='cold-start rounds, minimum 20')
    args = parser.parse_args()
    if args.rounds < 20:
        parser.error('--rounds must be at least 20')
    root = Path(__file__).resolve().parents[1]
    fixture_root = root / 'scripts/fixtures/database-startup'
    # Existing fixture constants only: never execute another check or copy production bodies.
    platform = literal_fixtures(root / 'scripts/check_host_runtime_status.py')
    for name in ('com/nice/mm/runtime/platform/HostRecoverySignals.java',
                 'com/nice/mm/runtime/RuntimeServices.java', 'com/nice/mm/runtime/RuntimeFeatures.java',
                 'com/nice/mm/runtime/HostStatusChecks.java', 'android/content/ContentResolver.java',
                 'android/app/Application.java',
                 'com/nice/mm/runtime/config/ConfigConnectionReceiver.java'):
        del platform[name]
    platform.update(literal_fixtures(fixture_root / 'platform.py'))
    extra = ['runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java',
             'runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseClient.java',
             'runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseExpiry.java',
             'runtime/src/main/java/com/nice/mm/runtime/platform/HostRecoverySignals.java',
             'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java',
             'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java',
             'runtime/src/main/java/com/nice/mm/runtime/host/RoomMemberNames.java',
             'runtime/src/main/java/com/nice/mm/runtime/config/ContactDirectoryProtocol.java',
             'runtime/src/main/java/com/nice/mm/runtime/config/EmojiChoiceProtocol.java',
             'runtime/src/main/java/com/nice/mm/runtime/config/ConfigConnectionReceiver.java']
    if args.source_ref:
        tracked = subprocess.check_output(['git', 'ls-tree', '-r', '--name-only', args.source_ref,
                                          'core/src/main/java'], cwd=root, text=True).splitlines()
        names = sorted(name for name in tracked if name.endswith('.java')) + extra
        sources = {name: subprocess.check_output(['git', 'show', f'{args.source_ref}:{name}'], cwd=root)
                   for name in names}
    else:
        names = sorted(str(path.relative_to(root)) for path in (root / 'core/src/main/java').rglob('*.java')) + extra
        sources = {name: (root / name).read_bytes() for name in names}
    digest = hashlib.sha256()
    for name, data in sorted(sources.items()):
        digest.update(name.encode() + b'\0' + data + b'\0')
    print(f'Production sources={args.source_ref or "working-tree"}; SHA256={digest.hexdigest()}', flush=True)
    with tempfile.TemporaryDirectory(prefix='nice-database-startup-') as temporary:
        work = Path(temporary)
        classes = work / 'classes'
        classes.mkdir()
        paths = []
        for name, data in sources.items():
            path = work / 'production' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            paths.append(path)
        for name, text in platform.items():
            path = work / 'platform' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        paths.extend(sorted((fixture_root / 'com').rglob('*.java')))
        subprocess.run(['javac', '--release', '17', '-d', str(classes), *map(str, paths)], check=True, timeout=60)
        if args.suite in ('all', 'database'):
            bad_signature = work / 'bad-signature'
            bad_signature.mkdir()
            subprocess.run(['javac', '--release', '17', '-d', str(bad_signature),
                            *map(str, sorted((fixture_root / 'signature').rglob('*.java')))], check=True, timeout=30)
            subprocess.run(['java', '-ea', '-cp', str(classes), 'com.nice.mm.runtime.DatabaseStartupChecks',
                            str(args.rounds), str(bad_signature)], check=True, timeout=60)
        if args.suite in ('all', 'configuration'):
            subprocess.run(['java', '-ea', '-cp', str(classes), 'com.nice.mm.runtime.ConfigurationStartupChecks',
                            str(args.rounds)], check=True, timeout=60)
    if not args.source_ref:
        changed = [name for name, data in sources.items() if (root / name).read_bytes() != data]
        if changed:
            raise RuntimeError(f'Production files changed during checks; rerun: {changed}')
    print('BOUNDARY: real Java production classes; Android/host/service/installer protocol doubles; '
          'no ART, Binder, real main Looper, WeChat field timing, business installer or device acceptance.', flush=True)


if __name__ == '__main__':
    main()
