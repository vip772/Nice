"""Source-only member-title page repair verification. No Gradle/APK, phone or CI calls."""
from pathlib import Path
import argparse
import concurrent.futures
import datetime
import hashlib
import json
import subprocess
import time

ROOT = Path(__file__).resolve().parents[4]
OUT = Path(__file__).resolve().parent / 'final'
BASELINE = '02659cd778218994251cec963ccdaee1894464ed'
CHECKS = {
    'compose': ['python3', '-B', 'scripts/check_payment_page_sdk.py'],
    'page': ['python3', '-B', 'scripts/check_member_title_page.py'],
    'old-page': ['python3', '-B', 'scripts/check_member_title_page.py', '--production-revision', BASELINE],
    'project': ['python3', '-B', 'scripts/check_project.py'],
}


def fingerprints():
    files = []
    for module in ('app', 'core', 'runtime', 'script-engine'):
        files += [p for p in (ROOT/module).rglob('*') if p.is_file() and p.suffix in ('.java', '.kt', '.kts', '.xml', '.pro') and 'build' not in p.parts]
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)}


def run(name):
    command = CHECKS[name]
    before = fingerprints()
    start = time.monotonic()
    with (OUT/(name+'.log')).open('w') as log:
        print('COMMAND ' + json.dumps(command), file=log, flush=True)
        result = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        print('EXIT ' + str(result.returncode), file=log)
    after = fingerprints()
    changed = [p for p in set(before)|set(after) if before.get(p) != after.get(p)]
    text = (OUT/(name+'.log')).read_text()
    expected_old = name == 'old-page'
    passed = result.returncode == 0 if not expected_old else result.returncode == 1 and ('infinity' in text.lower() or 'infinite' in text.lower())
    record = {'command': command, 'exitCode': result.returncode, 'expectedOldFailure': expected_old,
              'passed': passed and not changed, 'elapsedSeconds': round(time.monotonic()-start, 3),
              'inputCount': len(before), 'changedInputs': changed,
              'finishedAt': datetime.datetime.now(datetime.timezone.utc).isoformat(), 'log': name+'.log'}
    (OUT/(name+'-inputs.json')).write_text(json.dumps(after, indent=2)+'\n')
    (OUT/(name+'.json')).write_text(json.dumps(record, indent=2)+'\n')
    print(name+': '+('PASS' if record['passed'] else 'FAIL')+' exit='+str(result.returncode)+' drift='+str(len(changed)), flush=True)
    return record['passed']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--only', nargs='+', choices=CHECKS, default=list(CHECKS))
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
        results = list(executor.map(run, args.only))
    return 0 if all(results) else 1


if __name__ == '__main__':
    raise SystemExit(main())
