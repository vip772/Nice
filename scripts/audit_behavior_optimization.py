#!/usr/bin/env python3
"""Read-only source/ZIP/DEX inventory; counts are not reachability or performance proofs.
No Gradle, build, network, signing, or device interaction. APK is never rewritten.
"""
import argparse
import collections
import csv
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PATTERNS = {
    'hook': r'\b(?:modify|observe|after|scoped|hook|subscribe)\s*\(',
    'reflection': r'getDeclared(?:Method|Field|Constructor)|getMethods\(|Class\.forName|loadClass\(',
    'lifecycle': r'\b(?:close|cancel|cleanup|shutdown|unhook|unregister|removeCallbacks)\w*\s*\(',
    'thread_queue': r'new (?:Thread|Handler|.*Executor|.*Queue)|Executors\.|\.post(?:Delayed)?\(',
    'state': r'new (?:.*Map|.*Cache)|\bcache\(|WeakReference|ThreadLocal',
    'io': r'\b(?:FileInputStream|FileOutputStream|RandomAccessFile|Socket|openConnection|decodeFile|query|rawQuery)\b',
    'regex': r'\.matches\(|Pattern\.compile\(',
    'dynamic': r'\bnative\b|loadLibrary\(|DexClassLoader|InMemoryDexClassLoader|getIdentifier\(',
}


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


def source_inventory(root, out):
    names = subprocess.check_output(['git', 'ls-files', '-z'], cwd=root).decode().split('\0')
    files = [root / n for n in names if n and '/src/main/' in n and (root / n).is_file()]
    source = [p for p in files if p.suffix in {'.java', '.kt', '.c', '.cpp', '.h'}]
    totals = collections.defaultdict(lambda: collections.Counter(files=0, bytes=0, lines=0))
    sites = []
    with (out / 'sources.tsv').open('w') as handle:
        writer = csv.writer(handle, lineterminator=chr(10), delimiter='\t')
        writer.writerow(['path', 'bytes', 'lines', *PATTERNS])
        for p in sorted(source):
            rel = p.relative_to(root).as_posix()
            text = p.read_text()
            lines = text.splitlines()
            counts = collections.Counter()
            for no, line in enumerate(lines, 1):
                for label, pattern in PATTERNS.items():
                    if re.search(pattern, line):
                        counts[label] += 1
                        sites.append([rel, no, label])
            writer.writerow([rel, p.stat().st_size, len(lines), *[counts[k] for k in PATTERNS]])
            totals[rel.split('/')[0]].update(files=1, bytes=p.stat().st_size, lines=len(lines))
    with (out / 'review-sites.tsv').open('w') as handle:
        writer = csv.writer(handle, lineterminator=chr(10), delimiter='\t')
        writer.writerow(['path', 'line', 'review_category'])
        writer.writerows(sites)
    resources = []
    groups = collections.defaultdict(list)
    for p in sorted(set(files) - set(source)):
        data = p.read_bytes()
        rel = p.relative_to(root).as_posix()
        resources.append({'path': rel, 'bytes': len(data)})
        if data:
            groups[hashlib.sha256(data).hexdigest()].append(rel)
    save(out / 'resources.json', resources)
    save(out / 'source-summary.json', {
        'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root).decode().strip(),
        'scope': 'tracked production sources; regex sites are review leads, not dead code or full semantic validation',
        'modules': dict(totals), 'source_files': len(source), 'review_sites': len(sites),
        'non_source_inputs': len(resources),
        'identical_non_source_inputs': [v for v in groups.values() if len(v) > 1],
    })
    build_files = [n for n in names if n.endswith(('.gradle.kts', '.pro')) or n.startswith('.github/workflows/') or n == 'gradle.properties']
    save(out / 'build-inputs.json', [{'path': n, 'bytes': (root / n).stat().st_size} for n in build_files])


def uleb(data, pos):
    value = 0
    for shift in range(0, 35, 7):
        byte = data[pos]
        pos += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, pos
    raise ValueError('Invalid DEX ULEB128')


def dex_inventory(data):
    if not data.startswith(b'dex\n') or struct.unpack_from('<I', data, 40)[0] != 0x12345678:
        raise ValueError('Expected standard little-endian DEX')
    strings_n, strings_off = struct.unpack_from('<II', data, 56)
    types_n, types_off = struct.unpack_from('<II', data, 64)
    methods_n = struct.unpack_from('<I', data, 88)[0]
    classes_n, classes_off = struct.unpack_from('<II', data, 96)
    defined = 0
    classes = []
    for i in range(classes_n):
        cls_type = struct.unpack_from('<I', data, classes_off + 32 * i)[0]
        string_index = struct.unpack_from('<I', data, types_off + 4 * cls_type)[0]
        string_off = struct.unpack_from('<I', data, strings_off + 4 * string_index)[0]
        _, text_off = uleb(data, string_off)
        # Class descriptors in this artifact use ASCII. No user strings are exported.
        classes.append(data[text_off:data.index(0, text_off)].decode('ascii'))
        pos = struct.unpack_from('<I', data, classes_off + 32 * i + 24)[0]
        if pos:
            sf, pos = uleb(data, pos)
            inf, pos = uleb(data, pos)
            direct, pos = uleb(data, pos)
            virtual, pos = uleb(data, pos)
            defined += direct + virtual
    return {'bytes': len(data), 'string_ids': strings_n, 'type_ids': types_n,
            'method_ids': methods_n, 'defined_methods': defined, 'defined_classes': classes_n}, classes


def apk_inventory(apk, out):
    raw = apk.read_bytes()
    summary = {'name': apk.name, 'bytes': len(raw), 'sha256': hashlib.sha256(raw).hexdigest(),
               'source_commit': 'unproven; version name/code alone is insufficient', 'dex': [], 'native': []}
    groups = collections.defaultdict(lambda: collections.Counter(entries=0, compressed=0, uncompressed=0))
    duplicates = collections.defaultdict(list)
    classes = []
    with zipfile.ZipFile(apk) as z:
        infos = z.infolist()
        summary['duplicate_entry_names'] = [n for n, c in collections.Counter(i.filename for i in infos).items() if c > 1]
        for entry in infos:
            n = entry.filename
            category = 'dex' if re.fullmatch(r'classes\d*\.dex', n) else n.split('/')[0]
            groups[category].update(entries=1, compressed=entry.compress_size, uncompressed=entry.file_size)
            if category == 'dex':
                info, names = dex_inventory(z.read(entry))
                summary['dex'].append({'name': n, **info})
                classes.extend(names)
            elif n.startswith('lib/'):
                summary['native'].append({'name': n, 'bytes': entry.file_size, 'compressed': entry.compress_size})
            if entry.file_size > 0:
                duplicates[(entry.file_size, hashlib.sha256(z.read(entry)).hexdigest())].append(n)
        summary['xposed_entries'] = {n: z.read(n).decode().splitlines() for n in z.namelist()
                                     if n.startswith('META-INF/xposed/')}
    summary['zip_groups'] = dict(groups)
    summary['identical_entries'] = [names for names in duplicates.values() if len(names) > 1]
    summary['duplicate_defined_classes'] = [n for n, c in collections.Counter(classes).items() if c > 1]
    summary['class_families'] = {prefix: sum(n.startswith(prefix) for n in classes) for prefix in
                               ['Lcom/nice/', 'Lbsh/', 'Lorg/luckypray/', 'Lcom/android/dx/', 'Lio/github/libxposed/']}
    summary['verification_boundary'] = 'ZIP/DEX metadata only; no execution, R8 reachability, memory or speed conclusion'
    save(out / 'apk.json', summary)
    (out / 'apk-classes.txt').write_text('\n'.join(sorted(classes)) + '\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--apk', type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    source_inventory(args.root, args.out)
    if args.apk:
        apk_inventory(args.apk, args.out)
    print('PASS: read-only inventory written to', args.out)
