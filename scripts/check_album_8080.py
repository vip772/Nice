"""Compile current media/UI contracts against an SDK dependency set and exercise both isolated host ABIs."""
import argparse
import json
import re
import subprocess
import tempfile
from pathlib import Path

from check_media_features import fixtures, root, source


def host_sources(modern):
    files = dict(fixtures)
    for name in ('MediaFeatureChecks', 'AutoOriginalImage8080Checks', 'HalfScreenAlbumChecks'):
        files[f'com/nice/mm/runtime/{name}.java'] = (root / f'scripts/fixtures/media/{name}.java').read_text()
    if not modern:
        return files

    # Only host doubles and their callers are translated. The old declarations must not be
    # visible in this JVM: installing the 3180 selector, sender, launcher or task must fail.
    chat = 'com/tencent/mm/ui/chatting/'
    gallery = 'com/tencent/mm/plugin/gallery/ui/'
    dialog = 'com/tencent/mm/ui/halfscreen/'
    half = 'com/nice/mm/runtime/HalfScreenAlbumChecks.java'
    media = 'com/nice/mm/runtime/MediaFeatureChecks.java'
    rename = {
        'ak5/x1.java': 'qk5/z1.java', 'eo/e.java': 'ho/e.java', 'gk5/d.java': 'wk5/d.java',
        'hc5/l.java': 'yc5/l.java', 'tp5/a.java': 'lq5/a.java', 'rp5/e.java': dialog + 'k.java',
        chat + 'v4.java': chat + 's4.java', chat + 'k4.java': chat + 'h4.java',
        chat + 'component/hm.java': chat + 'component/sm.java',
        'com/tencent/mm/ui/gl.java': 'com/tencent/mm/ui/ol.java',
        'l93/b0.java': 'db3/a.java', 'l93/c0$$f.java': 'db3/e0$$e.java', 'l93/q3$$k.java': 'db3/s3$$k.java',
    }
    names = {
        'v4': 's4', 'k4': 'h4', 'hm': 'sm', 'gk5': 'wk5', 'ak5': 'qk5', 'x1': 'z1',
        'eo': 'ho', 'hc5': 'yc5', 'tp5': 'lq5', 'gl': 'ol', 'C0': 'I0', 'K0': 'Q0',
        'l93': 'db3', 'b0': 'a', 'c0$$f': 'e0$$e', 'q3$$k': 's3$$k',
        'i2': 'k2', 'j2': 'l2', 'k2': 'm2', 'T1': 'U1', 'U1': 'V1', 'V1': 'W1',
        'V8078_3180': 'V8080_3220',
    }
    token = re.compile(r'\b(?:' + '|'.join(map(re.escape, names)) + r')\b')
    for name in [*rename, chat + 'manager/c.java', gallery + 'AlbumPreviewUI.java', gallery + 'ImagePreviewUI.java',
                 dialog + 'MMHalfScreenDialogFragment.java', half, media]:
        text = token.sub(lambda match: names[match[0]], files.pop(name))
        if name == 'rp5/e.java':
            text = text.replace('package rp5;', 'package com.tencent.mm.ui.halfscreen;').replace('class e ', 'class k ')
        elif name == 'tp5/a.java':
            text = text.replace('void t(', 'void v(').replace('void z(', 'void B(').replace('void w(', 'void y(')
        elif name == half:
            text = text.replace('rp5.e.', 'com.tencent.mm.ui.halfscreen.k.')
        elif name.startswith('l93/') and '$$' in name:
            text = text.replace('public int calls;', 'public int calls, e, f=3;')
        elif name.startswith(gallery):
            field = 'v2' if name.endswith('/AlbumPreviewUI.java') else 'x2'
            text = text.replace('public int created;', f'public volatile int {field};public int created;')
        elif name == dialog + 'MMHalfScreenDialogFragment.java':
            text = text.replace('public int I0()', 'public int K0(){return 600;} public int I0()')
        files[rename.get(name, name)] = text
    # The shared host fixture also declares two other callers of the same chatting context.
    for name in (chat + 'component/a.java', chat + 'viewitems/b0.java'):
        files[name] = files[name].replace('gk5.d', 'wk5.d')
    return files


def run(work, sdk):
    meta = json.loads((sdk / 'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('Expected a successful SDK dependency build')
    runtime = root / 'runtime/src/main/java/com/nice/mm/runtime'
    production = [*(root / 'core/src/main/java').rglob('*.java'), runtime / 'RuntimeServices.java',
                  runtime / 'host/HostEnvironment.java', runtime / 'host/versions/HostCapabilityManifest.java',
                  *(runtime / 'features/media').glob('*.java'), *(runtime / 'host/media').glob('*.java')]
    classes = work / 'production'
    deps = [meta['classes_dir'], *meta['dependencies']]
    subprocess.run(['javac', '--release', '17', '-cp', ':'.join(deps), '-d', classes, *production], check=True)
    print(f'PASS current {len(production)} targeted SDK/API102 inputs; other classes from {sdk}', flush=True)
    tests = root / 'scripts/fixtures/album'
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    for modern in (False, True):
        out = work / ('3220' if modern else '3180')
        paths = [tests / 'AlbumChecks.java']
        if modern:
            paths.append(tests / 'Merge3220Checks.java')
        for name, text in host_sources(modern).items():
            path = out / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
            'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
        paths.append(root / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java')
        cp = ':'.join(map(str, (out, classes, xml, *deps)))
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', out, *paths], cwd=out, check=True)
        for suite in ['HalfScreenAlbumChecks', 'AlbumChecks'] + (['Merge3220Checks'] if modern else []):
            subprocess.run(['java', f'-Dnice.install.source={source}', f'-Dnice.install.files={out}',
                            '-cp', cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=60)
        print('PASS album', out.name, 'published manifest', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True, help='Dependency build directory containing validation.json')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='nice-next-album-') as temporary:
        run(Path(temporary), args.sdk)
