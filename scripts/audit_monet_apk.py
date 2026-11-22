"""Inventory supplied APK using DexSQL; never equates static inventory with UI coverage.
No APK build or device interaction. Decoded resources are optional, separately identified input.
"""
from pathlib import Path
import argparse, collections, hashlib, json, subprocess
import xml.etree.ElementTree as ET


def table(text, columns):
    rows = []
    for line in text.splitlines():
        values = [x.strip() for x in line.split('|')[1:-1]]
        if len(values) == columns and values[0].startswith('L'):
            rows.append(values)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, required=True)
    parser.add_argument('--dexsql', required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--resources', type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    def query(sql):
        return subprocess.check_output([args.dexsql, 'query', '-i', str(args.apk), '-s', sql], text=True)
    classes = dict(table(query('SELECT descriptor, superclass_descriptor FROM classes'), 2))
    def family(current, kind):
        seen = set()
        while current and current not in seen:
            if kind == 'views' and (current.startswith('Landroid/widget/') or current in {
                    'Landroid/view/View;', 'Landroid/view/ViewGroup;', 'Landroid/view/SurfaceView;',
                    'Landroid/view/TextureView;', 'Landroid/webkit/WebView;'}):
                return True
            if kind == 'activities' and current == 'Landroid/app/Activity;':
                return True
            if kind == 'fragments' and current in {'Landroid/app/Fragment;', 'Landroidx/fragment/app/Fragment;'}:
                return True
            if kind == 'drawables' and current.startswith('Landroid/graphics/drawable/'):
                return True
            seen.add(current)
            current = classes.get(current)
        return False
    counts = {}
    for kind in ('activities', 'fragments', 'views', 'drawables'):
        result = sorted(c for c in classes if family(c, kind))
        counts[kind] = len(result)
        (args.output / (kind + '.txt')).write_text('\n'.join(result) + '\n')
    methods = table(query("SELECT class_descriptor, name, descriptor FROM methods WHERE method_kind IS NOT NULL AND name IN ('onDraw','dispatchDraw','onDrawForeground','onCreateView','getLayoutId')"), 3)
    (args.output / 'render-methods.tsv').write_text('class\tname\tdescriptor\n' + ''.join('\t'.join(row) + '\n' for row in methods))
    calls = table(query("SELECT method, callee FROM method_calls WHERE method_name IN ('onDraw','dispatchDraw','onDrawForeground') AND ((callee_class = 'Landroid/graphics/Canvas;' AND callee_name IN ('drawColor','drawPaint','drawRect','drawRoundRect','drawPath','drawText','drawBitmap')) OR callee_name IN ('setColor','setColorFilter'))"), 2)
    (args.output / 'canvas-calls.tsv').write_text('method\tcallee\n' + ''.join('\t'.join(row) + '\n' for row in calls))
    candidates = {}
    for method, callee in calls:
        candidates.setdefault(method.split('->')[0], set()).add(callee)
    records = [{'class': name, 'calls': sorted(values), 'status': 'PENDING_SEMANTIC_REVIEW',
                'note': 'Static candidate discovery is not semantic review or runtime coverage.'}
               for name, values in sorted(candidates.items())]
    (args.output / 'canvas-candidates.json').write_text(json.dumps(records, indent=2) + '\n')
    summary = {'apk': str(args.apk), 'sha256': hashlib.file_digest(args.apk.open('rb'), 'sha256').hexdigest(),
               'classes': len(classes), 'transitive_families': counts, 'render_entrypoints': len(methods),
               'note': 'Static discovery only, NOT verified rendering coverage. Framework anchors account for Android implementations outside DEX.'}
    if args.resources:
        paths = sorted((args.resources / 'res').glob('layout*/*.xml'))
        tags, failed, hashes = collections.Counter(), [], {}
        for path in paths:
            hashes[str(path.relative_to(args.resources))] = hashlib.sha256(path.read_bytes()).hexdigest()
            try:
                for element in ET.parse(path).iter():
                    tags[element.tag] += 1
            except ET.ParseError:
                failed.append(str(path.relative_to(args.resources)))
        (args.output / 'layout-tags.json').write_text(json.dumps({'layout_files': len(paths), 'parse_failures': failed,
                    'tags': dict(tags.most_common())}, ensure_ascii=False, indent=2) + '\n')
        (args.output / 'layout-inputs.json').write_text(json.dumps(hashes, indent=2) + '\n')
        summary['decoded_resources'] = {'path': str(args.resources), 'layout_files': len(paths),
            'provenance': 'Separate input; decoded layout hashes do not establish equality with APK binary resources.'}
    (args.output / 'inventory.json').write_text(json.dumps(summary, indent=2) + '\n')
    print(json.dumps(summary, indent=2))


if __name__ == '__main__':
    main()
