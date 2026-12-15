"""JDK-only actual hidden-entry installer/lifecycle checks with explicit Android/3180 doubles.
Full Android/API102/Compose type checking is separately provided by check_home_bar_ui.py.
"""
from pathlib import Path
import subprocess
import tempfile
from entry_visibility_fixtures import build

ROOT = Path(__file__).resolve().parents[1]

def check_profile(v8080):
    with tempfile.TemporaryDirectory(prefix='nice-hidden-entries-') as temporary:
        work = Path(temporary)
        fixtures = []
        for name, text in build(v8080).items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text + '\n')
            fixtures.append(path)
        sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
        sources += list((ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/entryvisibility').glob('*.java'))
        sources += list((ROOT / 'runtime/src/main/java/com/nice/mm/runtime/features/entryvisibility').glob('*.java'))
        sources += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/platform/HostRecoverySignals.java',
                    ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java',
                    ROOT / 'scripts/fixtures/entryvisibility/EntryVisibilityChecks.java']
        subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(work),
                        *map(str, sources + fixtures)], check=True)
        subprocess.run(['java', '-cp', str(work), 'fixture.EntryVisibilityChecks', *(['8080'] if v8080 else [])], check=True, timeout=60)

def main():
    check_profile(False)
    check_profile(True)
    print('PASS source logic, Nice generations/budgets, cleanup and native-failure boundaries; no Gradle/APK/device acceptance')

if __name__ == '__main__':
    main()
