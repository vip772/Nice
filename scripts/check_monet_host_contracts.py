"""Verify only the supplied 3180 UI declarations/resources; never modifies the host tree.

Use --host-root for an apktool decoding. --record writes hashes/signatures, not source or pixels.
The in-repository record preserves provenance when the external input is unavailable.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CONTRACTS = {
    'smali_classes14/com/tencent/mm/ui/widget/MMNeat7extView.smali': {
        'super': 'Lcom/tencent/neattextview/textview/view/NeatTextView;',
        'methods': ['<init>(Landroid/content/Context;Landroid/util/AttributeSet;)V'],
        'fields': [], 'body': ['Lcom/tencent/neattextview/textview/view/NeatTextView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V'],
    },
    'smali_classes14/kw5/g.smali': {
        'super': 'Ljava/lang/Object;',
        'methods': ['r(Landroid/content/Context;Landroid/view/View;Ljava/lang/String;Ljava/lang/String;I)Landroid/graphics/drawable/Drawable;'],
        'fields': [], 'body': ['->newDrawable()Landroid/graphics/drawable/Drawable;'],
    },
    'smali_classes12/com/tencent/mm/ui/chatting/viewitems/go.smali': {
        'super': 'Lcom/tencent/mm/ui/chatting/viewitems/b0;',
        'methods': ['H(Landroid/view/LayoutInflater;Landroid/view/View;)Landroid/view/View;'],
        'fields': [], 'body': ['0x7f0e03d8', 'Lcom/tencent/mm/ui/chatting/viewitems/jh;-><init>(Landroid/view/LayoutInflater;I)V'],
    },
    'smali_classes12/com/tencent/mm/ui/chatting/viewitems/zn.smali': {
        'super': 'Lcom/tencent/mm/ui/chatting/viewitems/b0;',
        'methods': ['H(Landroid/view/LayoutInflater;Landroid/view/View;)Landroid/view/View;'],
        'fields': [], 'body': ['0x7f0e0382', 'Lcom/tencent/mm/ui/chatting/viewitems/jh;-><init>(Landroid/view/LayoutInflater;I)V'],
    },
    'smali_classes10/com/tencent/mm/ui/chatting/viewitems/jh.smali': {
        'super': 'Landroid/widget/RelativeLayout;',
        'methods': ['<init>(Landroid/view/LayoutInflater;I)V'],
        'fields': [], 'body': ['Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;'],
    },
    'smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali': {
        'super': 'Landroid/widget/FrameLayout;',
        'methods': ['j2(I)V', 'x()V', 'x1()V', 'setAppPanelVisible(I)V'],
        'fields': ['m5:Landroid/widget/ImageView;', 'b5:Lkj5/f5;', 'h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;'],
        'body': ['0x7f0e02fd', '0x7f0a4dd3', '0x7f110678', '0x7f060141',
                 'Lcom/tencent/mm/ui/zk;->e(Landroid/content/Context;II)Landroid/graphics/drawable/Drawable;',
                 'Landroid/widget/PopupWindow;->showAtLocation(Landroid/view/View;III)V',
                 'Landroid/view/View;->setActivated(Z)V', 'Landroid/view/View;->setVisibility(I)V'],
        'methodBodies': {'setAppPanelVisible(I)V': [
            '->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;',
            'Landroid/view/View;->setVisibility(I)V', '->setAppPanelTipVisible(Z)V']},
    },
    'smali_classes3/com/tencent/mm/pluginsdk/ui/ChatFooterPanel.smali': {
        'super': 'Landroid/widget/LinearLayout;',
        'methods': ['setVisibility(I)V'],
        'fields': [], 'body': ['Landroid/view/View;->setVisibility(I)V'],
        'methodBodies': {'setVisibility(I)V': ['invoke-super {p0, p1}, Landroid/view/View;->setVisibility(I)V']},
    },
    'smali_classes8/com/tencent/mm/api/SmileyPanel.smali': {
        'super': 'Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;',
        'methods': [], 'fields': [], 'body': [],
    },
    'smali_classes12/com/tencent/mm/view/SmileyPanelImpl.smali': {
        'super': 'Lcom/tencent/mm/api/SmileyPanel;',
        'methods': ['setVisibility(I)V'], 'fields': [], 'body': [],
        'methodBodies': {'setVisibility(I)V': [
            'invoke-super {p0, p1}, Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;->setVisibility(I)V']},
    },
    'smali_classes16/com/tencent/mm/pluginsdk/ui/chat/AppPanel.smali': {
        'super': 'Landroid/widget/LinearLayout;',
        'methods': ['x(I)V'],
        'fields': [], 'body': ['0x7f0e018e'],
    },
    'smali_classes11/com/tencent/mm/ui/LauncherUI.smali': {
        'super': 'Lcom/tencent/mm/plugin/secdata/ui/MMSecDataFragmentActivity;',
        'methods': ['onConfigurationChanged(Landroid/content/res/Configuration;)V', 'onMultiWindowModeChanged(Z)V'],
        'fields': [], 'body': ['Lcom/tencent/mm/autogen/events/MultiWindowModeChangedEvent;'],
    },
    'smali_classes11/com/tencent/mm/ui/chatting/ChattingUI.smali': {
        'super': 'Lcom/tencent/mm/plugin/secdata/ui/MMSecDataFragmentActivity;',
        'methods': ['onConfigurationChanged(Landroid/content/res/Configuration;)V', 'onCreate(Landroid/os/Bundle;)V'],
        'fields': [], 'body': ['0x7f0a49c5', '->o7()Lcom/tencent/mm/ui/chatting/ChattingUIFragment;'],
    },
    'smali_classes8/com/tencent/mm/plugin/profile/ui/ContactInfoUI.smali': {
        'super': 'Lcom/tencent/mm/ui/base/preference/MMPreference;',
        'methods': ['onConfigurationChanged(Landroid/content/res/Configuration;)V', 't7()V', 'x7()V'],
        'fields': [], 'body': ['->setBackground(Landroid/graphics/drawable/Drawable;)V'],
    },
    'smali_classes10/com/tencent/mm/ui/widget/MMSwitchBtn.smali': {
        'super': 'Landroid/view/View;',
        'methods': ['onDraw(Landroid/graphics/Canvas;)V', 'setOffColor(I)V', 'setEnabled(Z)V', 'a(Z)V'],
        'fields': ['B:I', 'C:I', 'D:I'],
        'body': ['->B:I', '->C:I', '->D:I', 'Landroid/graphics/Paint;->setColor(I)V'],
    },
    'smali_classes6/com/tencent/mm/ui/widget/imageview/WeImageView.smali': {
        'super': 'Lcom/tencent/mm/view/x2c/X2CImageView;',
        'methods': ['setIconColor(I)V', 'getIconColor()I', 'onDraw(Landroid/graphics/Canvas;)V'],
        'fields': ['f:I'], 'body': ['->f:I', '->n:Z'],
    },
    'smali_classes14/com/tencent/neattextview/textview/view/NeatTextView.smali': {
        'super': 'Landroid/view/View;',
        'methods': ['setTextColor(I)V', 'getCurrentTextColor()I', 'getWrappedTextView()Landroid/widget/TextView;', 'm()V'],
        'fields': ['i:Landroid/content/res/ColorStateList;', 'o:I'],
        'body': ['->i:Landroid/content/res/ColorStateList;', '->getWrappedTextView()Landroid/widget/TextView;'],
    },
    'smali_classes10/com/tencent/mm/ui/TabIconView.smali': {
        'super': 'Landroid/widget/ImageView;',
        'methods': ['a(IIIZ)V', 'onDraw(Landroid/graphics/Canvas;)V', 'setFocusAlpha(I)V'],
        'fields': ['m:Landroid/graphics/Paint;', 'n:Landroid/graphics/Paint;'],
        'body': ['->drawBitmap(', '->setColorFilter(Landroid/graphics/ColorFilter;)'],
    },
    'smali_classes11/com/tencent/mm/ui/chatting/component/v2.smali': {
        'super': 'Lcom/tencent/mm/ui/chatting/component/a;',
        'methods': ['A0(I)V', 'y0()V'], 'fields': ['e:Landroid/graphics/Bitmap;', 'f:Landroid/widget/ImageView;'],
        'body': ['->setImageDrawable(Landroid/graphics/drawable/Drawable;)V', '->setBackgroundColor(I)V'],
    },
    'smali_classes16/com/tencent/mm/ui/MMActivity.smali': {
        'super': 'Lcom/tencent/mm/ui/MMFragmentActivity;', 'methods': ['setActionbarColor(I)V'], 'fields': [],
        'body': ['->p0(I)V'],
    },
}
CONTRACTS['smali_classes6/nt5/p4.smali'] = {
    'super': 'Landroid/graphics/drawable/Drawable;',
    'methods': ['draw(Landroid/graphics/Canvas;)V', 'onBoundsChange(Landroid/graphics/Rect;)V'],
    'fields': ['a:Z', 'b:Z', 'd:I', 'e:I', 'f:I', 'g:Landroid/graphics/Paint;', 'h:Landroid/graphics/Paint;', 'o:I', 'p:I', 'q:I'],
    'body': ['->onBoundsChange(Landroid/graphics/Rect;)V', '->setShader(Landroid/graphics/Shader;)', '->setShadowLayer(FFFI)V', '->p:I', '->o:I', '->f:I', '->d:I', '->e:I'],
}
CONTRACTS['smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali']['methods'].append('E(Z)V')
CONTRACTS['smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali']['body'] += [
    '0x7f0a7199', 'Lnt5/p4;-><init>(Landroid/content/Context;ZZLkotlin/jvm/internal/i;)V',
    'Lnt5/j0;-><init>(FFFIFLkotlin/jvm/internal/i;)V',
    'Landroid/graphics/drawable/LayerDrawable;-><init>([Landroid/graphics/drawable/Drawable;)V',
]
CONTRACTS['smali_classes12/com/tencent/mm/ui/chatting/viewitems/kb.smali'] = {
    'super': 'Lcom/tencent/mm/ui/chatting/viewitems/h0;',
    'methods': ['b(Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/ui/chatting/viewitems/kb;Lgk5/d;Ljava/lang/Boolean;)V'],
    'fields': [], 'body': ['0x7f080461', '0x7f080497', '0x7f0804b5', '0x7f08053c', '->setBackgroundResource(I)V'],
}
CONTRACTS['smali_classes12/com/tencent/mm/ui/chatting/viewitems/to.smali'] = {
    'super': 'Lcom/tencent/mm/ui/chatting/viewitems/h0;',
    'methods': ['b(Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/ui/chatting/viewitems/to;Lgk5/d;Ljava/lang/Boolean;)V'],
    'fields': [], 'body': ['0x7f080461', '0x7f080497', '0x7f0804b5', '0x7f08053c', '->setBackgroundResource(I)V'],
}
CONTRACTS['smali_classes17/e0/v1.smali'] = {
    'super': 'Landroid/graphics/drawable/Drawable;',
    'methods': ['<init>(Landroid/content/Context;Lkotlin/jvm/internal/i;)V', 'draw(Landroid/graphics/Canvas;)V',
                'onBoundsChange(Landroid/graphics/Rect;)V', 'setAlpha(I)V', 'setColorFilter(Landroid/graphics/ColorFilter;)V'],
    'fields': ['c:Landroid/graphics/Paint;', 'd:Landroid/graphics/Paint;', 'e:Landroid/graphics/Path;', 'f:Landroid/graphics/Path;'],
    'body': ['0x7f060c4f', '0x7f060c50', '0x7f060c51', '->c:Landroid/graphics/Paint;',
             '->setShadowLayer(FFFI)V', '->setAlpha(I)V', '->drawPath(Landroid/graphics/Path;Landroid/graphics/Paint;)V'],
}
CONTRACTS['smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali']['methods'] += [
    'C(Landroid/content/Context;Z)V', 'setVoiceRcdBtnPressed(Z)V', 'h1()Z']
CONTRACTS['smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali']['fields'] += ['p:Landroid/widget/Button;', 't2:Z', 'Q7:Z']
CONTRACTS['smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali']['body'] += [
    '0x7f0a1c39', 'Le0/v1;-><init>(Landroid/content/Context;Lkotlin/jvm/internal/i;)V',
    '->h1()Z', '->E(Z)V', '->setPressed(Z)V', '0x7f080ece', '0x7f080ed3', '0x7f081428']
RESOURCE_IDS = {
    ('id', 'd9e'): '0x7f0a1c39', ('id', 'p6x'): '0x7f0a7199', ('id', 'bkk'): '0x7f0a0f76',
    ('drawable', 'ahj'): '0x7f080ece', ('drawable', 'd87'): '0x7f080ed3', ('drawable', 'awn'): '0x7f081428',
    ('color', 'f1'): '0x7f060c4f', ('color', 'gm'): '0x7f060c50', ('color', 'gp'): '0x7f060c51',
    ('id', 'k_b'): '0x7f0a4dd3',
    ('id', 'k_g'): '0x7f0a4dd7',
    ('id', 'k_l'): '0x7f0a4ddb',
    ('id', 'k_r'): '0x7f0a4de1',
    ('id', 'ka6'): '0x7f0a4df2',
    ('raw', 'icons_filled_voice2txt_cursor'): '0x7f110678',
    ('color', 'a4'): '0x7f060141',

    ('id','jmc'): '0x7f0a49c5', ('layout','y_'): '0x7f0e0454',
    ('drawable','mh'): '0x7f0804b5', ('drawable','o_'): '0x7f08053c',
    ('drawable','bzp'): '0x7f080460', ('drawable','bzu'): '0x7f080495',
    ('drawable','bzq'): '0x7f080461', ('drawable','bzw'): '0x7f080497',
    ('layout','ul'): '0x7f0e0382', ('layout','w7'): '0x7f0e03d8',
    ('drawable','bfj'): '0x7f080f80', ('drawable','c7x'): '0x7f080f81',
    ('id','bka'): '0x7f0a0f66', ('id','bkb'): '0x7f0a0f67', ('id','bkl'): '0x7f0a0f77',
    ('id','bki'): '0x7f0a0f73', ('id','bhm'): '0x7f0a0ef2',
    ('color','ahl'): '0x7f060215', ('color','adn'): '0x7f060216', ('color','ado'): '0x7f060217',
}
EXTRA = ["res/layout/t8.xml", "res/layout/hy.xml", "res/drawable/ahj.xml", "res/drawable/d87.xml", "res/drawable/awn.xml", "res/layout/e10.xml", "res/drawable/at0.xml", 'apktool.yml', 'res/values/public.xml', 'res/values/colors.xml', 'res/values-night/colors.xml',
         'res/drawable/mh.xml', 'res/drawable/o_.xml', 'res/drawable/azm.xml',
         'res/layout/v9.xml', 'res/layout/ul.xml', 'res/layout/w7.xml', 'res/layout/ss.xml', 'res/layout/t2.xml',
         'res/layout/byv.xml', 'res/layout/bz2.xml',
         'res/drawable-xxhdpi/bzp.9.png', 'res/drawable-night-xxhdpi/bzp.9.png',
         'res/drawable-xxhdpi/bzu.9.png', 'res/drawable-night-xxhdpi/bzu.9.png']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--host-root', type=Path, required=True)
    parser.add_argument('--record', type=Path)
    args = parser.parse_args()
    host = args.host_root.resolve()
    version = (host/'apktool.yml').read_text()
    assert re.search(r'versionCode:\s*3180\b', version)
    assert re.search(r'versionName:\s*8\.0\.78\b', version)
    evidence = {'versionName': '8.0.78', 'versionCode': 3180, 'scope': 'Read-only smali/resource contracts, not ART or rendered pixels', 'files': {}}
    for relative, contract in CONTRACTS.items():
        path = host/relative
        text = path.read_text()
        assert '.super '+contract['super'] in text, relative
        for method in contract['methods']:
            assert any(line.startswith('.method ') and line.endswith(' '+method) for line in text.splitlines()), (relative, method)
        for field in contract['fields']:
            assert any(line.startswith('.field ') and line.endswith(' '+field) for line in text.splitlines()), (relative, field)
        for literal in contract['body']:
            assert literal in text, (relative, literal)
        for method, literals in contract.get('methodBodies', {}).items():
            bodies = re.findall(r'^\.method [^\n]* ' + re.escape(method) + r'\n(.*?)^\.end method', text, re.M | re.S)
            assert len(bodies) == 1, (relative, method)
            for literal in literals:
                assert literal in bodies[0], (relative, method, literal)
        evidence['files'][relative] = {'sha256': hashlib.sha256(path.read_bytes()).hexdigest(), **contract}
    public = {(entry.attrib['type'], entry.attrib['name']): entry.attrib['id'] for entry in ET.parse(host/'res/values/public.xml').getroot()}
    assert all(public.get(key) == value for key, value in RESOURCE_IDS.items())
    voice = ET.parse(host/'res/layout/e10.xml').getroot()
    android = '{http://schemas.android.com/apk/res/android}'
    cursor = voice.find("./FrameLayout[@android:id='@id/ka6']/RelativeLayout[@android:id='@id/k_r']/RelativeLayout[@android:id='@id/k_l']/ImageView[@android:id='@id/k_b']", {'android': android[1:-1]})
    assert cursor is not None
    assert any(node.get(android+'id') == '@id/k_g' and node.get(android+'background') == '@drawable/at0' for node in voice.iter())
    footer = ET.parse(host/'res/layout/t8.xml').getroot()
    footer_nodes = {node.get(android+'id'): node for node in footer.iter() if node.get(android+'id')}
    assert footer_nodes['@id/p6x'].tag == 'Button' and footer_nodes['@id/p6x'].get(android+'background') == '@drawable/ahj'
    assert footer_nodes['@id/d9e'].tag == 'LinearLayout' and footer_nodes['@id/d9e'].get(android+'background') == '@drawable/ahj'
    assert any(node.get(android+'id') == '@id/bkk' and node.tag == 'com.tencent.mm.ui.widget.cedit.api.MMFlexEditText'
               for node in footer_nodes['@id/d9e'].iter())
    assert footer_nodes['@id/bkc'].tag == 'com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom'
    assert footer_nodes['@id/bhm'].tag == 'com.tencent.mm.pluginsdk.ui.chat.AppPanel'
    assert footer_nodes['@id/bhm'] in list(footer_nodes['@id/bkc'].iter())
    chat_layout = ET.parse(host/'res/layout/y_.xml').getroot()
    assert chat_layout.get('{http://schemas.android.com/apk/res/android}id') == '@id/jmc'
    for selector, leaf in [('mh', 'bzp'), ('o_', 'bzu')]:
        xml = ET.parse(host/f'res/drawable/{selector}.xml').getroot()
        assert xml.tag == 'selector' and any('@drawable/'+leaf == node.attrib.get('{http://schemas.android.com/apk/res/android}drawable') for node in xml)
    for layout, resource in [('ul', 'mh'), ('w7', 'o_')]:
        xml = ET.parse(host/f'res/layout/{layout}.xml').getroot()
        bodies = [node for node in xml.iter() if node.get(android+'id') == '@id/bkl']
        assert len(bodies) == 1 and bodies[0].tag == 'com.tencent.mm.ui.widget.MMNeat7extView'
        assert bodies[0].get(android+'background') == '@drawable/'+resource
    for relative in EXTRA:
        evidence['files'].setdefault(relative, {'sha256': hashlib.sha256((host/relative).read_bytes()).hexdigest()})
    evidence['resourceIds'] = {kind+'/'+name: value for (kind,name), value in RESOURCE_IDS.items()}
    if args.record:
        target = args.record.resolve()
        if target == host or host in target.parents:
            raise ValueError('Evidence output must be outside the user-supplied decoded tree')
        if target.exists():
            assert json.loads(target.read_text()) == evidence, 'Evidence drift: inspect before updating the retained record'
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(json.dumps(evidence, indent=2, ensure_ascii=False)+'\n')
    print(f'PASS supplied WeChat 8.0.78/3180: {len(CONTRACTS)} actual smali contracts, {len(RESOURCE_IDS)} resource IDs, selectors and {len(evidence["files"])} frozen files')
    print('No host source, media, credentials or user content copied; no modifications under decoded input')


if __name__ == '__main__':
    main()
