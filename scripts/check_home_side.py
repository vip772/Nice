"""Reproducible side/immersive static contracts plus retained local 3180 signatures."""
from pathlib import Path
import hashlib
import json
import re

root = Path(__file__).resolve().parents[1]
inventory = json.loads((root / 'docs/evidence/home-side/host-3180-inventory.json').read_text())
for item in inventory:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
contracts = {item['class']: item for item in inventory}
assert {'Lcom/tencent/mm/ui/LauncherUI;', 'Ljo5/y0;', 'Lcom/tencent/mm/ui/FindMoreFriendsUI;',
        'Lcom/tencent/mm/ui/MoreTabUI;', 'Lcom/tencent/mm/storage/f9;'}.issubset(contracts)
assert any(method['name'] == 'getView' and method['signature'] == '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;'
           for method in contracts['Ljo5/y0;']['methods'])
for folder in ('sidepanel', 'immersive'):
    for source in (root / 'runtime/src/main/java/com/nice/mm/runtime/host' / folder).glob('*'):
        if source.suffix not in ('.java', '.kt'):
            continue
        text = source.read_text()
        assert not re.search(r't\.mma|Hchat|hchat|de\.robv\.android\.xposed|Executors\.|new Thread|ThreadPoolExecutor', text), source
side = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/PanelServices.kt').read_text()
assert 'HomeServices' not in side
assert 'nice-side-media' in side and 'configurationScheduled' in side
assert 'onEnterBegin' in side and 'onExitBegin' in side and 'Chat_User' in side
assert 'attachments.prepare' in side and 'prepared.getValue' in side
assert 'SidePanelSettingsEditor' not in (root / 'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/HomeSidePanelDrawer.kt').read_text()
page = (root / 'app/src/main/java/com/nice/mm/ui/HomeSidePanelPage.kt').read_text()
assert all(label in page for label in ('极光流幕', '星轨脉冲', 'PaymentChoiceRow', 'MaterialTheme', 'HomeSidePanelPage', 'ImmersivePage'))
assert 'HomeSidePanelSettings.ID' in (root / 'runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java').read_text()
assert 'ImmersiveSettings.ID' in (root / 'runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java').read_text()
print('PASS retained native DEX hashes/signatures, independent owner/media mapping, source chat anchors, API102-only boundaries and Nice page wiring')
print('Platform boundary: static contracts do not establish ART/real rendering, media/network or performance acceptance')
# Repair contracts: stale native listeners may never resolve the current generation's singleton.
for name in ('HomeSidePanelRuntime.kt','HomeSidePanelDrawer.kt','SidePanelEffects.kt','PanelMediaView.kt','PanelWeather.kt'):
    text=(root/'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel'/name).read_text()
    assert 'PanelServices.of(' not in text and 'PanelServices.require(' not in text,name
route=(root/'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/HomeSidePanelPageLauncher.kt').read_text()
assert 'com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI' in route
effect=(root/'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel/AvatarHeaderEffect.kt').read_text()
assert 'drawOval' in effect and 'contour.close()' in effect and 'drawArc' not in effect
print('PASS repair owner binding, verified settings route and closed full-ring effect')
