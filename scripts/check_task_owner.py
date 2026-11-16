"""Compile real pure-Java task ownership and execute deterministic cancellation races.

--source-ref reads an older production snapshot without checkout, using the same new tests.
No Android, dependency download, Gradle, APK, or native host substitution.
"""
import argparse
import hashlib
from pathlib import Path
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-ref', help='production Git revision for an old-code control')
    parser.add_argument('--rounds', type=int, default=100)
    args = parser.parse_args()
    if args.rounds < 1:
        parser.error('--rounds must be positive')
    root = Path(__file__).resolve().parents[1]
    if args.source_ref:
        names = subprocess.check_output(['git', 'ls-tree', '-r', '--name-only', args.source_ref,
                                         'core/src/main/java'], cwd=root, text=True).splitlines()
        production = {name: subprocess.check_output(['git', 'show', args.source_ref + ':' + name], cwd=root)
                      for name in names if name.endswith('.java')}
    else:
        production = {str(path.relative_to(root)): path.read_bytes()
                      for path in sorted((root / 'core/src/main/java').rglob('*.java'))}
    driver = root / 'core/src/test/java/com/nice/mm/core/TaskOwnerChecks.java'
    digest = hashlib.sha256()
    for name, data in sorted(production.items()):
        digest.update(name.encode() + b'\0' + data + b'\0')
    print('Production source=' + (args.source_ref or 'working-tree') + '; SHA256=' + digest.hexdigest(), flush=True)
    with tempfile.TemporaryDirectory(prefix='nice-task-owner-') as temporary:
        work = Path(temporary)
        sources = []
        for name, data in production.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            sources.append(path)
        classes = work / 'classes'
        classes.mkdir()
        subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(classes),
                        *map(str, sources), str(driver)], check=True, timeout=60)
        subprocess.run(['java', '-cp', str(classes), 'com.nice.mm.core.TaskOwnerChecks', str(args.rounds)],
                       check=True, timeout=45)
    if not args.source_ref:
        changed = [name for name, data in production.items() if (root / name).read_bytes() != data]
        if changed:
            raise RuntimeError('Production changed during checks: ' + ', '.join(changed))
    print('PASS real TaskOwner/SharedTasks; deterministic executor boundary and real worker interleavings', flush=True)


if __name__ == '__main__':
    main()
