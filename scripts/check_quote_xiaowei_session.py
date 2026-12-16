"""Compile the owned 3220 session and run its offline lifecycle contract doubles."""
import argparse
import json
from pathlib import Path
import subprocess
from quote_xiaowei_session_fixtures import fixtures

ROOT = Path(__file__).resolve().parents[1]


def run(work: Path):
    work.mkdir(parents=True, exist_ok=False)
    sources = []
    for name, text in fixtures().items():
        path = work / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        sources.append(path)
    core = ROOT / 'core/src/main/java/com/nice/mm/core'
    sources += [core / 'feature/FeatureInvocation.java', core / 'feature/FeatureInterceptor.java',
                core / 'host/HostReflection.java', core / 'host/HostProfile.java',
                *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java',
                                                        'BudgetCache.java', 'KeyedCallbacks.java')),
                ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiSession.java',
                ROOT / 'scripts/fixtures/quote-xiaowei/QuoteSessionChecks.java']
    classes = work / 'classes'
    compiled = subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-encoding', 'UTF-8',
                               '-d', str(classes), *map(str, sources)], capture_output=True, text=True)
    (work / 'compile.txt').write_text(compiled.stdout + compiled.stderr, encoding='utf-8')
    print(compiled.stdout + compiled.stderr, end='')
    if compiled.returncode:
        raise SystemExit(compiled.returncode)
    checked = subprocess.run(['java', '-ea', '-cp', str(classes),
                              'com.nice.mm.runtime.host.quotexiaowei.QuoteSessionChecks'],
                             capture_output=True, text=True)
    (work / 'checks.txt').write_text(checked.stdout + checked.stderr, encoding='utf-8')
    (work / 'results.json').write_text(json.dumps({
        'compileExitCode': compiled.returncode, 'checksExitCode': checked.returncode,
        'boundary': 'JDK17; production Session/KeyedCallbacks with reduced 3220 ABI and deterministic '
                    'Java queue/destructor doubles; no ART hooks, JNI, network, WeChat runtime or APK build',
    }, ensure_ascii=False, indent=2), encoding='utf-8')
    print(checked.stdout + checked.stderr, end='')
    raise SystemExit(checked.returncode)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    run(parser.parse_args().work)
