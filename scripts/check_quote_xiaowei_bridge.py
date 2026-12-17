"""Exercise production bridge scheduling/file ownership with small offline host substitutes."""
import argparse
import json
from pathlib import Path
import re
import subprocess
from quote_xiaowei_bridge_fixtures import FIXTURES

ROOT = Path(__file__).resolve().parents[1]


def run(work: Path):
    work.mkdir(parents=True, exist_ok=False)
    sources = []
    for name, text in FIXTURES.items():
        path = work / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        sources.append(path)
    core = ROOT / 'core/src/main/java/com/nice/mm/core'
    sources += [
        *(core / 'host' / name for name in ('HostReflection.java', 'HostProfile.java', 'CapabilityKey.java', 'CapabilityLease.java')),
        core / 'xiaowei/QuoteXiaoweiCards.java', core / 'xiaowei/QuoteXiaoweiOperation.java',
        *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java', 'BudgetCache.java')),
        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/QuoteXiaoweiProtocol.java',
        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java',
        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java',
        ROOT / 'scripts/fixtures/quote-xiaowei/QuoteBridgeChecks.java',
    ]
    classes = work / 'classes'
    compiled = subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-encoding', 'UTF-8',
                               '-d', str(classes), *map(str, sources)], capture_output=True, text=True)
    (work / 'compile.txt').write_text(compiled.stdout + compiled.stderr, encoding='utf-8')
    print(compiled.stdout + compiled.stderr, end='')
    if compiled.returncode:
        raise SystemExit(compiled.returncode)
    checked = subprocess.run(['java', '-ea', '-cp', str(classes),
                              'com.nice.mm.runtime.host.quotexiaowei.QuoteBridgeChecks', str(work / 'files')],
                             capture_output=True, text=True)
    (work / 'checks.txt').write_text(checked.stdout + checked.stderr, encoding='utf-8')
    match = re.search(r'checks=(\d+) bridgeStorePeak=(\d+) sharedHandoffPeak=(\d+)', checked.stdout)
    result = {'compileExitCode': compiled.returncode, 'checksExitCode': checked.returncode,
              'boundary': 'JDK17 production Bridge, QuoteSourceMedia and real filesystem; Session/Store/Download/Android/codec doubles; '
                          'deterministic admitted-worker interleavings, no real JNI/database/bitmap decode'}
    if match:
        result.update(zip(('assertions', 'bridgeStorePeak', 'sharedHandoffPeak'), map(int, match.groups())))
    (work / 'results.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(checked.stdout + checked.stderr, end='')
    raise SystemExit(checked.returncode)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    run(parser.parse_args().work)
