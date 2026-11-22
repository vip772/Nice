"""Index direct APK Canvas evidence without treating automatic indexing as semantic review.
This is an offline audit; it installs no runtime hooks. Decodes exact candidate classes
with DexSQL and records method hashes, paint/color references and signed constants.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess


def inspect(item, apk, dexsql):
    result = subprocess.run([dexsql, '-t', '2', 'decode', '-i', str(apk), '--class', item['class']],
                            text=True, capture_output=True, timeout=120)
    if result.returncode:
        raise RuntimeError('Cannot decode ' + item['class'] + ': ' + result.stderr[:300])
    text = result.stdout
    methods = []
    for block in re.findall(r'^\.method[^\n]*\n.*?^\.end method', text, re.M | re.S):
        calls = [line.strip() for line in block.splitlines()
                 if 'Landroid/graphics/Canvas;->' in line or re.search(r'->setColor(?:Filter)?\(', line)]
        if not calls:
            continue
        literals = []
        for match in re.finditer(r'\bconst(?:/high16|/16|/4)?\s+\w+,\s+(-?0x[0-9a-fA-F]+|-?\d+)\b', block):
            value = int(match.group(1), 0) & 0xffffffff
            rgb = ((value >> 16) & 255, (value >> 8) & 255, value & 255)
            if value >> 24 == 255 and max(rgb) - min(rgb) <= 10:
                literals.append(f'0x{value:08x}')
        methods.append({'signature': block.splitlines()[0],
                        'sha256': hashlib.sha256(block.encode()).hexdigest(),
                        'calls': calls, 'neutral_literal_candidates': sorted(set(literals)),
                        'paint_fields': sorted(set(re.findall(r'L[^\s,]+;->[^\s,]+:Landroid/(?:graphics/Paint|text/TextPaint);', block))),
                        'integer_fields': sorted(set(re.findall(r'L[^\s,]+;->[^\s,]+:I', block)))})
    return {'class': item['class'], 'source': 'DexSQL decode directly from supplied APK',
            'decoded_methods_sha256': hashlib.sha256(text.encode()).hexdigest(),
            'status': 'INDEXED_REQUIRES_SEMANTIC_REVIEW', 'methods': methods,
            'boundary': 'A literal or Canvas call does not establish chrome role, reachability or runtime coverage.'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, required=True)
    parser.add_argument('--dexsql', required=True)
    parser.add_argument('--candidates', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    items = json.loads(args.candidates.read_text())
    results = [inspect(item, args.apk, args.dexsql) for item in items]
    record = {'apk_sha256': hashlib.file_digest(args.apk.open('rb'), 'sha256').hexdigest(),
              'classes': len(results), 'methods': sum(len(item['methods']) for item in results),
              'semantic_review_complete': False, 'entries': results}
    args.output.write_text(json.dumps(record, indent=2) + '\n')
    print('PASS direct APK body index:', record['classes'], 'classes,', record['methods'], 'Canvas/Paint methods; semantic review remains separate')


if __name__ == '__main__':
    main()
