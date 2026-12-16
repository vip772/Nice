"""Compile production homepage colour code with SDK/API102 and run explicit JVM host/widget doubles.
No Gradle/APK, ART/pixel, real input or long-term performance acceptance.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import subprocess
import tempfile
from home_text_color_fixtures import build
ROOT = Path(__file__).resolve().parents[1]

def contracts():
    inventory = json.loads((ROOT/'docs/evidence/home-text-color/host-3180-inventory.json').read_text())
    expected = {
        'Lcom/tencent/mm/ui/conversation/o2;': [('getView','(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')],
        'Lcom/tencent/mm/ui/contact/e;': [('getView','(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')],
        'Lcom/tencent/mm/ui/base/preference/g0;': [('getView','(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')],
        'Ljo5/i0;': [('a','(ILjo5/s;Ljo5/z;Lcom/tencent/mm/storage/k4;)V'),('b','(Ljo5/s;Landroid/view/View;)V')],
        'Lcom/tencent/mm/ui/gd;': [('onCreateView','(Ljava/lang/String;Landroid/content/Context;Landroid/util/AttributeSet;)Landroid/view/View;')],
        'Lcom/tencent/mm/view/recyclerview/WxRecyclerAdapter;': [('O','(Landroidx/recyclerview/widget/k3;I)V'),('P','(Landroidx/recyclerview/widget/k3;ILjava/util/List;)V')],
    }
    for owner, methods in expected.items():
        item = next(i for i in inventory if i['class']==owner)
        path = Path(item['dex'])
        assert path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest()==item['sha256'], path
        declared = {(m['name'],m['signature']):m for m in item['methods']}
        for signature in methods:
            flags = declared[signature]['flags']
            assert not flags & (8 | 1024), (owner,signature,'must be concrete instance')
    print('PASS frozen 3180 DEX hashes and eight exact native declarations (including source O/P bridges)',flush=True)
    page = (ROOT/'app/src/main/java/com/nice/mm/ui/HomeTextColorPage.kt').read_text()
    screens = (ROOT/'app/src/main/java/com/nice/mm/ui/FeatureScreens.kt').read_text()
    group = (ROOT/'app/src/main/java/com/nice/mm/ui/TextColorPage.kt').read_text()
    bubble_switch=group.index('MessageBubbleSettings.ENABLED')
    bubble_page=group.index('MessageBubbleSettings.ROUTE')
    message_switch=group.index('FeatureSwitchNavigationCard(\n                title = S.TITLE', bubble_page)
    message_page=group.index('navigate(S.ROUTE)')
    home_switch=group.index('FeatureSwitchNavigationCard(\n                title = H.TITLE')
    home_page=group.index('navigate(H.ROUTE)')
    assert bubble_switch < bubble_page < message_switch < message_page < home_switch < home_page, \
        'Each text/bubble settings page must follow its own switch in the group list'
    navigation = (ROOT/'app/src/main/java/com/nice/mm/ui/NiceApp.kt').read_text()
    editor = (ROOT/'app/src/main/java/com/nice/mm/ui/GradientEditor.kt').read_text()
    assert all(token in page for token in ('MaterialTheme', 'FeatureSwitchCard', 'GradientEditor', 'collapseDuplicate = false', 'colorStops = 2'))
    assert 'onRestoreDefault = { model.update(key, "") }' in page and '恢复微信原色' in page
    assert 'onRestoreDefault: (() -> Unit)? = null' in editor and 'stops = normalized(defaultValue)' in editor
    assert 'route == HomeTextColorSettings.ROUTE' in screens and 'navigate(H.ROUTE)' in group
    assert 'substringBeforeLast' in navigation and 'MessageTextColorSettings.GROUP_ROUTE -> Categories.CHAT.route' in navigation
    for path in (ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/homecolor').glob('*.kt'):
        text = path.read_text()
        assert not any(token in text for token in ('t.mma', 'hchat', 'Hchat', 'de.robv.android.xposed')), path
    print('PASS Nice routes/theme/group/back hierarchy, native reset and source-independent runtime branding contracts',flush=True)

def run(work, reuse):
    contracts()
    work.mkdir(parents=True,exist_ok=True)
    if not reuse:
        subprocess.run(['python3',str(ROOT/'scripts/check_message_details.py')],check=True,
            env=dict(os.environ,NICE_MESSAGE_WORK=str(work)))
        subprocess.run(['python3',str(ROOT/'scripts/check_message_text_color.py'),'--reuse-message-work',str(work)],check=True)
    sdk=work/'sdk'
    assert sdk.is_dir() and (work/'textcolor').is_dir(), 'Need same-session compiled message and textcolor graphs'
    extra=work/'homecolor';extra.mkdir(exist_ok=True)
    deps=[sdk,Path('/tmp/nice-stage2/api102.jar'),Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar'),
          Path('/usr/lib/android-sdk/platforms/android-36/android.jar')]
    libs=Path('/tmp/pl-kotlin-libs')
    production=sorted((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/homecolor').glob('*.kt'))
    production+=sorted((ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/homecolor').glob('*.kt'))
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
        '-Xfriend-paths='+str(sdk),'-classpath',':'.join(map(str,deps)),'-d',str(extra),*map(str,production)],check=True)
    paths=[]
    for name,text in build(work).items():
        p=extra/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(p)
    paths+=[ROOT / "scripts/fixtures/homecolor/HomeTextColorChecks.java"]
    cp=':'.join(map(str,[extra,work/'textcolor',work,*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(extra),*map(str,paths)],check=True)
    subprocess.run(['java','-cp',str(extra)+':/tmp/join-json-20240303.jar:'+cp,
                    'com.nice.mm.runtime.HomeTextColorChecks'],check=True,timeout=90)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work',type=Path,help='Keep same-session compiler/test output here')
    parser.add_argument('--reuse-message-work',type=Path,help='Recompile home runtime against a verified same-session SDK/textcolor graph')
    args=parser.parse_args()
    if args.reuse_message_work: run(args.reuse_message_work,True)
    elif args.work: run(args.work,False)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-home-color-') as tmp: run(Path(tmp),False)
