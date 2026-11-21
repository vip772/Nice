#!/usr/bin/env python3
"""Verify static profile evidence against the given original APK and retained DEX.

This does not execute the application or production hooks. It verifies file
identity, actual resource/bytecode contracts and the old narrow admission gate.
Runtime/pixel/JVM acceptance must be recorded separately by the implementing agent.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile

BASELINE = 'c0dbde8ae686b94a9fc21b1c04f1d459f0d133ad'
EXPECTED_DEX = '3cac020aa6023c113acc6c0b8d6b916e1b2773534696228d7b9a9a9a657d74f4'
EXPECTED_ARSC = '77df5a62c87714aa3b24d41270208fa5cddee91215c018dce8bd538709901ad6'
METHODS = {
    'ordinary_and_story_background': 'Lcom/tencent/mm/plugin/profile/ui/ContactInfoUI;->x7()V',
    'story_setup': 'Lcom/tencent/mm/plugin/profile/ui/ContactInfoUI;->t7()V',
    'main_layout': 'Lcom/tencent/mm/plugin/profile/ui/ContactInfoUI;->getLayoutView()Landroid/view/View;',
    'header_bind': 'Lcom/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference;->B(Landroid/view/View;)V',
    'header_holder': 'Lqy3/ab;-><init>(Lcom/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference;Landroid/view/View;)V',
    'action_config': 'Lcom/tencent/mm/plugin/profile/m0;->Q(Lcom/tencent/mm/ui/base/preference/q;Lcom/tencent/mm/storage/y3;ZI)Z',
    'action_bind': 'Lcom/tencent/mm/ui/base/preference/ButtonPreference;->B(Landroid/view/View;)V',
    'action_create': 'Lcom/tencent/mm/ui/base/preference/ButtonPreference;->C(Landroid/view/ViewGroup;)Landroid/view/View;',
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def run(args, cwd=None):
    result = subprocess.run(args, cwd=cwd, text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError(f'Command failed ({result.returncode}): {args[0]}: {result.stderr[-1000:]}')
    return result.stdout


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apk', required=True)
    parser.add_argument('--dex', required=True)
    parser.add_argument('--output', required=True)
    parser.add_argument('--color-dex', default='/tmp/wechat8078_dex/classes6.dex')
    args = parser.parse_args()
    here = Path(__file__).resolve().parent
    root = here.parents[3]
    apk_evidence = here / 'apk'
    metadata = json.loads((apk_evidence / 'resources.json').read_text())
    assert metadata['resources_arsc_sha256'] == EXPECTED_ARSC
    with zipfile.ZipFile(args.apk) as apk:
        assert sha(apk.read('resources.arsc')) == EXPECTED_ARSC
        dex_sha = sha(apk.read('classes8.dex'))
        assert dex_sha == EXPECTED_DEX == sha(Path(args.dex).read_bytes())
        color_dex_sha = sha(apk.read('classes6.dex'))
        assert color_dex_sha == sha(Path(args.color_dex).read_bytes())
        layouts = []
        for name, expected in [('r/p/a2l.xml', '23fd01338e57d763fb4b15e17f38bafd4ebd29933419524fe085ddf22c02d7b4'),
                               ('r/p/dpx.xml', 'b7b9a09003558c14321555eb596ba65f2749a24728a74765102d977280c66c4c'),
                               ('r/z/b8k.xml', '4ec5c4f63d585b4f8d620edad743d2ddd1dd2e6585eaddf5a5b0e4ed4ef321e1')]:
            digest = sha(apk.read(name))
            assert digest == expected
            layouts.append({'entry': name, 'sha256': digest})
    resources = {item['id']: item for item in metadata['resources']}
    assert resources['0x7f0e054e']['value'] == 'r/p/dpx.xml'
    styles = {item['id']: {value['name']: value['data'] for value in item['values']}
              for item in metadata['style_attributes']}
    assert styles['0x7f120028'] == {'0x7f0403fb': '0x7f08118a', '0x7f0403fc': '0x7f08118c'}
    assert styles['0x7f120023'] == {'0x7f0403fb': '0x7f08118b', '0x7f0403fc': '0x7f08118d'}
    pixels = json.loads((apk_evidence / 'patch-pixels.json').read_text())
    expected_colors = [('r/z/anz.9.png', '#00000000', '#ffededed'),
                       ('r/z/ao0.9.png', '#00000000', '#ff111111'),
                       ('r/z/ao1.9.png', '#ffffffff', '#ffededed'),
                       ('r/z/ao2.9.png', '#ff191919', '#ff111111')]
    for patch, (name, top, bottom) in zip(pixels['patches'], expected_colors, strict=True):
        assert patch['entry'] == name
        assert (patch['width'], patch['height']) == (21, 190)
        assert patch['argb_histogram'] == {top: 3864, bottom: 126}
        assert patch['row_runs'] == [{'first_y': 0, 'last_y': 183, 'colors_per_row': {top: 21}},
                                     {'first_y': 184, 'last_y': 189, 'colors_per_row': {bottom: 21}}]
        assert patch['nine_patch_chunks'][0]['x_divs'] == patch['nine_patch_chunks'][0]['y_divs'] == 2
    decoded = {name: run(['dexsql', 'decode', '--input', args.dex, '--method', descriptor])
               for name, descriptor in METHODS.items()}
    assert 'const v5, 0x7f0403fc' in decoded['ordinary_and_story_background']
    assert 'const v5, 0x7f0403fb' in decoded['ordinary_and_story_background']
    assert '->s:Lcom/tencent/mm/ui/widget/listview/PullDownListView;' in decoded['ordinary_and_story_background']
    assert 'const v4, 0x7f0e054e' in decoded['main_layout']
    assert 'const v3, 0x7f0403fb' in decoded['story_setup']
    assert 'const v0, 0x7f15005c' in decoded['action_config']
    assert 'contact_profile_send' in decoded['action_config'] and 'contact_profile_voip' in decoded['action_config']
    assert 'const v0, 0x7f0a15fa' in decoded['action_config']
    assert 'const v0, 0x7f0a38f8' in decoded['action_bind'] and 'const v0, 0x7f0a6943' in decoded['action_bind']
    assert 'const v0, 0x7f0e17c1' in decoded['action_create']
    color_descriptor = 'Lcom/tencent/mm/ui/zk;->f(Landroid/graphics/drawable/Drawable;I)Landroid/graphics/drawable/Drawable;'
    filter_decoded = run(['dexsql', 'decode', '--input', args.color_dex, '--method', color_descriptor])
    assert 'Landroid/graphics/PorterDuffColorFilter;' in filter_decoded
    assert 'Landroid/graphics/PorterDuff$Mode;->SRC_ATOP:' in filter_decoded
    assert '->setColorFilter(Landroid/graphics/ColorFilter;)V' in filter_decoded
    assert '->setAlpha(I)V' in filter_decoded
    action_metadata = json.loads((apk_evidence / 'actions/resources.json').read_text())
    action_colors = [item for item in action_metadata['resources'] if item['id'] == '0x7f060157']
    assert {(item['config'], item['data']) for item in action_colors} == {('unspecified', '0xff576b95'), ('night', '0xff7d90a9')}
    action_layout = (apk_evidence / 'actions/r_p_c_e.xml.txt').read_text()
    action_xml = (apk_evidence / 'actions/r_b_b8.xml.txt').read_text()
    assert 'id/m7k(0x7f0a5ba2)' in action_layout
    assert '<ImageView id(0x010100d0)=@id/h5n(0x7f0a38f8)' in action_layout
    assert '<TextView id(0x010100d0)=@id/o3b(0x7f0a6943)' in action_layout
    assert 'raw/profile_chat_icon(0x7f110a55)' in action_xml and 'raw/phone_video_regular(0x7f110a19)' in action_xml
    assert 'const/4 v2, 0x0\n    invoke-virtual {v1, v2}, Landroid/view/View;->setBackground' in decoded['story_setup']
    source = 'runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetServices.java'
    baseline = run(['git', 'show', f'{BASELINE}:{source}'], root)
    # Old production code is checked, not just a hand-built old fixture.
    assert 'Integer storyTop = original.getClass() == NinePatchDrawable.class && isMeList(view)' in baseline
    assert 'if (role == Role.BACKGROUND) return surfaces && isMeList(view);' in baseline
    assert 'root.getId() == ME_ROOT_ID' in baseline
    assert 'private static final int ME_ROOT_ID = 0x7f0a5403;' in baseline
    drawable_source = 'runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetDrawableTheme.java'
    drawable_baseline = run(['git', 'show', f'{BASELINE}:{drawable_source}'], root)
    assert 'NinePatchDrawable' not in drawable_baseline
    dpx = (apk_evidence / 'r_p_dpx.xml.txt').read_text()
    assert 'ProfileDispatchTouchEventLayout id(0x010100d0)=@id/jlw(0x7f0a49b4)' in dpx
    assert 'PullDownListView id(0x010100d0)=@0x0102000a' in dpx
    record = {
        'scope': 'Static APK/DEX/baseline contracts only. No live hierarchy, HWUI pixels, ART, R8 or performance acceptance.',
        'baseline': BASELINE,
        'apk_sha256': pixels['apk_sha256'],
        'resources_arsc_sha256': EXPECTED_ARSC,
        'classes8_dex_sha256': dex_sha,
        'classes6_dex_sha256': color_dex_sha,
        'icon_color_method': {'descriptor': color_descriptor, 'decoded_text_sha256': sha(filter_decoded.encode()),
                              'decoded_line_count': len(filter_decoded.splitlines()),
                              'semantics': 'mutate().setColorFilter(new PorterDuffColorFilter(opaque RGB,SRC_ATOP)); drawable alpha is original color alpha; no custom Paint field.'},
        'profile_action_contract': {'preference_xml': 'r/b/b8.xml', 'layout': 'r/p/c_e.xml',
                                   'root': 'LinearLayout/0x7f0a5ba2; send-only root rewritten to 0x7f0a15fa',
                                   'inner': 'unnumbered LinearLayout',
                                   'title': 'TextView/0x7f0a6943', 'icon': 'ImageView/0x7f0a38f8',
                                   'original_color': 'color/fp->Link_100: default #ff576b95, night #ff7d90a9',
                                   'semantic_scope': 'Native profile ButtonPreference action rows; default root is shared by voip, say-hi, add/accept actions, not unique to voip.',
                                   'icon_boundary': 'Raw host SVG has an explicit SRC_ATOP color filter. IMAGE tint alone has not been shown to supersede this filter. Public SDK36 PorterDuffColorFilter lacks color/mode getters.'},
        'dexsql_version': run(['dexsql', '--version']).strip(),
        'decoded_methods': [{'purpose': name, 'descriptor': METHODS[name], 'decoded_text_sha256': sha(text.encode()),
                             'decoded_line_count': len(text.splitlines())} for name, text in decoded.items()],
        'layouts': layouts,
        'baseline_sources': [{'path': source, 'sha256': sha(baseline.encode())},
                             {'path': drawable_source, 'sha256': sha(drawable_baseline.encode())}],
        'observed_contracts': {
            'ordinary_profile': 'ContactInfoUI.x7 no active story branch uses el.d(context, attr/hg=0x7f0403fc), assigned to field s:PullDownListView.',
            'story_profile': 'ContactInfoUI.x7 can use attr/hf=0x7f0403fb or clear s background; t7 also sets hf then may clear it.',
            'profile_layout': 'ProfileDispatchTouchEventLayout/jlw(0x7f0a49b4) > LinearLayout/jlv(0x7f0a49b3) > unnumbered RelativeLayout > exact PullDownListView/android.R.id.list.',
            'head_shape': 'a2l has transparent root color/a9e; image/0x7f0a14f4 has shape b8k whose solid color/c is white or night #191919. This is not evidence of bitmap avatar recoloring.',
            'old_gate': 'Known patch hashes are already registered, but only isMeList admits BACKGROUND and the two-tone story patch. That root is 0x7f0a5403, unlike profile root 0x7f0a49b4.',
            'opaque_boundary': 'ao1/ao2 are opaque in every encoded pixel; anz/ao0 contain 184 fully transparent rows and must not make an unconditional effective-background claim.'
        },
        'result': 'PASS actual APK identity, resource aliases, four patch encoded color/alpha contracts, native bytecode references, old production exclusion and profile-layout mismatch'
    }
    Path(args.output).write_text(json.dumps(record, ensure_ascii=False, indent=2) + '\n')
    print(record['result'])


if __name__ == '__main__':
    main()
