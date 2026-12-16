"""Check the production 3220 downloader against a reduced offline callback protocol fixture."""
import argparse
import json
from pathlib import Path
import subprocess
from quote_xiaowei_download_fixtures import FIXTURES

ROOT = Path(__file__).resolve().parents[1]


def run(work: Path):
    work.mkdir(parents=True, exist_ok=False)
    sources = []
    for name, text in FIXTURES.items():
        path = work / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        sources.append(path)
    sources += [
        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiDownload.java',
        ROOT / 'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
        ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java',
        ROOT / 'scripts/fixtures/quote-xiaowei/QuoteDownloadChecks.java',
    ]
    classes = work / 'classes'
    compiled = subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-encoding', 'UTF-8',
                               '-d', str(classes), *map(str, sources)], capture_output=True, text=True)
    (work / 'compile.txt').write_text(compiled.stdout + compiled.stderr, encoding='utf-8')
    print(compiled.stdout + compiled.stderr, end='')
    if compiled.returncode:
        raise SystemExit(compiled.returncode)
    checked = subprocess.run(['java', '-ea', '-cp', str(classes),
                              'com.nice.mm.runtime.host.quotexiaowei.QuoteDownloadChecks'],
                             capture_output=True, text=True)
    (work / 'checks.txt').write_text(checked.stdout + checked.stderr, encoding='utf-8')
    (work / 'results.json').write_text(json.dumps({
        'compileExitCode': compiled.returncode, 'checksExitCode': checked.returncode,
        'boundary': 'JDK17; reduced 3220 concrete-holder/UTF-8/latch completion contract; '
                    'no ART, native library, host application, networking or native-holder teardown proof',
    }, ensure_ascii=False, indent=2), encoding='utf-8')
    print(checked.stdout + checked.stderr, end='')
    raise SystemExit(checked.returncode)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    run(parser.parse_args().work)
