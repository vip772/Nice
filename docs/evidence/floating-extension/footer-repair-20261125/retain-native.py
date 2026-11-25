"""Retain bounded native 3180 layout/animation evidence, no app execution or private UI data."""
from pathlib import Path
import hashlib
import json
import re
import subprocess

ROOT = Path(__file__).resolve().parents[4]
OUT = Path(__file__).resolve().parent / 'native'
DECODED = Path('/sdcard/Download/wechat8078_decoded')
OUT.mkdir(exist_ok=True)
report = {'scope': 'Read-only retained 3180 decoded input; no ART/rendering acceptance', 'inputs': {}}
def load(relative):
    path = DECODED / relative
    raw = path.read_bytes()
    report['inputs'][relative] = hashlib.sha256(raw).hexdigest()
    return raw.decode()
def method(text, signature):
    found = re.search(r'^\.method [^\n]* ' + re.escape(signature) + r'\n.*?^\.end method', text, re.M | re.S)
    if not found:
        raise ValueError('Missing exact native method: ' + signature)
    return found.group(0)
footer = load('smali_classes3/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.smali')
for signature in ('s2(IZI)V', 'u2(ZLjava/lang/Runnable;I)V', 'v2(ZLjava/lang/Runnable;)V'):
    body = method(footer, signature)
    if signature.startswith(('u2', 'v2')):
        assert '0xc8' in body and '->alpha(F)' in body and '->withEndAction(' in body
    (OUT / (signature.split('(')[0] + '.smali')).write_text(body + '\n')
# Exact excerpt of structural IDs/backgrounds; the full XML also contains input text declarations.
layout = load('res/layout/t8.xml')
ids = ('bfp', 'bl8', 'ssr', 'bl9', 'jtw', 'bkc', 'bhm', 'bhn')
lines = [line.strip() for line in layout.splitlines() if any('android:id="@id/' + key + '"' in line for key in ids)]
assert any('@id/ssr' in line and 'android:background=' not in line for line in lines)
assert any('@id/bl8' in line and 'android:background="@color/b"' in line for line in lines)
(OUT / 't8-structure.txt').write_text('\n'.join(lines) + '\n')
colors = load('res/values/colors.xml')
report['colors'] = {name: re.search(r'<color name="' + name + r'">([^<]+)', colors).group(1) for name in ('b', 'a9e')}
report['native_footer_field'] = 'f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;'
assert '.field public f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;' in footer
report['git_base'] = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
(OUT / 'inputs.json').write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n')
print('PASS retained real t8 ssr-null/bl8-fill structure and s2/u2/v2 native alpha/end-action evidence; no pixels')
