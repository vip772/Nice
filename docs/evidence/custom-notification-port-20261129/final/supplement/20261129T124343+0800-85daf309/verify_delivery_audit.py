"""Read-only recheck of the Nice delivery evidence audit; never compile or run suites.

Usage: python3 -B <this-script> --repo /root/Nice --audit <delivery-audit.json>
The existing delivery-audit JSON documents accepted historical mismatches. Missing
or changed current inputs, changed archives, unexpected history, and bad receipt
links produce a nonzero exit. Binaries and generated fixtures remain at original
locations; this script reads their bytes only and writes nothing.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import subprocess
import zipfile


def fingerprint(path):
    path = Path(path)
    if not path.is_file():
        return None
    digest = hashlib.sha256()
    count = 0
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
            count += len(block)
    return {'bytes': count, 'sha256': digest.hexdigest()}


def canonical(value):
    data = json.dumps(value, sort_keys=True, separators=(',', ':'), ensure_ascii=True).encode()
    return hashlib.sha256(data).hexdigest()


def load(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))


def json_pointer(value, pointer):
    for part in pointer.split('/')[1:] if pointer else []:
        key = part.replace('~1', '/').replace('~0', '~')
        value = value[int(key)] if isinstance(value, list) else value[key]
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', required=True, type=Path)
    parser.add_argument('--audit', required=True, type=Path)
    args = parser.parse_args()
    root = args.repo.resolve()
    report = load(args.audit)
    errors = []
    def require(ok, message):
        if not ok:
            errors.append(message)
    def target(path):
        path = Path(path)
        return path if path.is_absolute() else root / path

    index = report['resultsIndex']
    require(fingerprint(target(index['path'])) == {'bytes': index['bytes'], 'sha256': index['sha256']}, 'results index changed')
    original = load(target(index['path']))
    evidence_paths = set()
    for row in original['evidence']:
        evidence_paths.add(row['path'])
        require(fingerprint(target(row['path'])) == {'bytes': row['bytes'], 'sha256': row['sha256']}, 'indexed evidence changed: ' + row['path'])
    for row in report['archiveCopies']:
        require(fingerprint(target(row['archive'])) == {'bytes': row['bytes'], 'sha256': row['sha256']}, 'supplement changed: ' + row['archive'])
    for row in report.get('generatedDeliverables', []):
        require(fingerprint(target(row['path'])) == {'bytes': row['bytes'], 'sha256': row['sha256']}, 'audit implementation changed: ' + row['path'])
    for name, check in original['checks'].items():
        for path in [check['receipt'], *check['logs']]:
            require(path in evidence_paths and target(path).is_file(), 'check path not indexed: ' + path)
        receipt = load(target(check['receipt']))
        exits = [c.get('exitCode', c.get('exit_code')) for c in receipt.get('commands', [])]
        require(exits == check['commandExitCodes'] and all(code == 0 for code in exits), 'receipt exits differ: ' + name)
    for pair in report['snapshotPairs']:
        before = load(target(pair['beforeArchive']))
        after = load(target(pair['afterArchive']))
        require(before == after and pair['equal'], 'before/after mismatch: ' + pair['label'])

    comparison_count = 0
    historical_mismatch_sets = 0
    for row in report['hashSets']:
        source = row['mapSource']
        if source['kind'] == 'json':
            expected = json_pointer(load(target(source['path'])), source.get('pointer', ''))
        elif source['kind'] == 'fixture-literals':
            tree = ast.parse(target(source['path']).read_text())
            literals = next(ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'FIXTURES' for t in node.targets))
            expected = {str(Path(source['generatedBase']) / name): hashlib.sha256((text + '\n').encode()).hexdigest() for name, text in literals.items()}
        elif source['kind'] == 'diagnosis-changes':
            expected = {item['path']: item['sha256'] for item in load(target(source['path']))['changes']}
        else:
            errors.append('unknown map source: ' + row['label'])
            continue
        actual = {}
        for name in expected:
            path = Path(name)
            path = path if path.is_absolute() else Path(row['relativePathBase']) / path
            value = fingerprint(path)
            actual[name] = value['sha256'] if value else None
        comparison_count += len(expected)
        require(len(expected) == row['count'], 'map count changed: ' + row['label'])
        require(canonical(expected) == row['expectedMapSha256'], 'recorded map changed: ' + row['label'])
        require(canonical(actual) == row['currentMapSha256'], 'current map differs from audit: ' + row['label'])
        if row['historicalOnly']:
            historical_mismatch_sets += actual != expected
        else:
            require(actual == expected, 'current input mismatch: ' + row['label'])
    for row in report['sdk']['dependencyRows']:
        require(fingerprint(row['resolvedPath']) == {'bytes': row['bytes'], 'sha256': row['sha256']}, 'SDK lock dependency changed: ' + row['resolvedPath'])
    for command in report['recordedCommands']:
        require(command['exitCode'] == 0, 'nonzero recorded exit')
        require(fingerprint(target(command['archiveLog'])) == command['logFingerprintNow'], 'recorded command log changed: ' + command['archiveLog'])
        location, pointer = command['exactCommandLocation'].split('#', 1)
        exact = json_pointer(load(target(location)), pointer)
        require(canonical(exact['command']) == command['commandSha256'], 'command link changed: ' + command['group'])
    sdk_verification = load(target(report['supplementalEntryReceipts']['sdk']['path']))
    require(sdk_verification['commands'][0]['exitCode'] == 0 and sdk_verification['status'] == 'PASS', 'SDK outer entry is not PASS')
    contacts = load(target(report['supplementalEntryReceipts']['contacts']['path']))
    require(contacts['process_exit_code'] == contacts['entry_receipt_exit_code'] == 0 and not contacts['timed_out'], 'contact entry is not PASS')

    native = report['native3180']
    receipt = load(root / 'docs/evidence/custom-notification-port-20261129/final/native3180/result.json')
    with zipfile.ZipFile(receipt['apk']) as apk:
        manifest_sha = hashlib.sha256(apk.read('AndroidManifest.xml')).hexdigest()
        require(manifest_sha == native['currentBinaryManifest']['sha256'], 'binary manifest changed')
        for row in native['dex']:
            embedded = apk.read(row['entry'])
            require(hashlib.sha256(embedded).hexdigest() == row['expected']['sha256'] and len(embedded) == row['expected']['bytes'], 'embedded DEX changed: ' + row['entry'])
            require(fingerprint(row['retainedPath']) == row['expected'], 'retained DEX changed: ' + row['entry'])
    source = root / 'scripts/inspect_custom_notification_host.py'
    tree = ast.parse(source.read_text())
    constants = next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'CONTRACTS' for t in n.targets))
    archive_by_source = {c['source']: target(c['archive']) for c in report['archiveCopies']}
    native_source_dir = Path(next(e['source'] for e in original['evidence'] if e['path'].endswith('/native3180/result.json'))).parent
    for contract in receipt['contracts']:
        role = contract['role']
        require(constants.get(role) == (contract['dex'], contract['descriptor'], contract['accessFlags'], contract['anchor']), 'current native constants changed: ' + role)
        signature = archive_by_source[str(native_source_dir / (role + '-signature.txt'))].read_text()
        rows = [[v.strip() for v in line.split('|')[1:-1]] for line in signature.splitlines() if line.startswith('|')]
        rows = [row for row in rows if row and row[0].startswith('L')]
        require(rows == [[contract['descriptor'], str(contract['accessFlags'])]], 'native signature differs: ' + role)
        code = archive_by_source[str(native_source_dir / (role + '.smali.txt'))].read_text()
        require(contract['anchor'] is None or contract['anchor'] in code, 'native anchor absent: ' + role)
    for name, anchors in native['logAnchorChecks'].items():
        text = archive_by_source[str(native_source_dir / name)].read_text()
        require(all(anchor in text for anchor in anchors), 'native scalar/caller anchor absent: ' + name)
    head = subprocess.run(['git', 'rev-parse', 'HEAD'], cwd=root, capture_output=True, text=True)
    index = subprocess.run(['git', 'diff', '--cached', '--name-only'], cwd=root, capture_output=True, text=True)
    require(head.returncode == index.returncode == 0 and head.stdout.strip() == report['head'] and not index.stdout.strip(), 'HEAD/index differs')
    require(comparison_count == report['summary']['hashComparisons'], 'hash comparison total differs')
    require(historical_mismatch_sets == report['summary']['historicalMismatchSetCount'], 'historical mismatch count differs')
    result = {'status': 'PASS_READ_ONLY_RECHECK' if not errors else 'FAIL', 'indexedEvidence': len(original['evidence']), 'verbatimSupplementCopies': len(report['archiveCopies']), 'hashComparisons': comparison_count, 'historicalMismatchSets': historical_mismatch_sets, 'errors': errors, 'compileOrRegression': False}
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0 if not errors else 1


if __name__ == '__main__':
    raise SystemExit(main())
