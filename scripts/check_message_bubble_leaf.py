"""Partial bubble model/image checks. No feature runtime, registration, UI, archive or device claim.
Always compile current production core/HostEnvironment/image sources; no Gradle or APK.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
import tempfile
from bubble_image_fixtures import SOURCES
from check_home_text_color_source import methods
ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path('/root/pl/app/src/main/java/t/mma/hooks/items/messagebubble')

def fingerprint(paths):
    return {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}

def source_check():
    source = (SOURCE/'MessageBubbleStore.kt').read_text()
    port = (ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt').read_text()
    names = ['hasRawNinePatchBorder','markerSpan','buildNinePatchChunk','recommendedTextColor']
    old, new = methods(source), methods(port)
    for name in names:
        assert re.sub(r'\s+','',old[name]) == re.sub(r'\s+','',new[name]),name
    start = '    private class MessageBubbleDrawable'
    source_drawable = source[source.index(start):source.index('    private const val TAG')]
    port_drawable = port[port.index(start):port.index('    private const val NO_COLOR')]
    assert re.sub(r'\s+','',source_drawable.replace('HchatMessageBubble','NiceMessageBubble')) == re.sub(r'\s+','',port_drawable)
    settings = (SOURCE/'MessageBubbleSettings.kt').read_text()
    expected = re.findall(r'(\w+)\("([^"]+\.image)", "([^"]+)", MessageBubbleKind\.(\w+), (false|true), (false|true)\)',settings)
    actual = re.findall(r'(\w+)\("([^"]+\.image)", "([^"]+)", Kind\.(\w+), (false|true), (false|true)\)',
        (ROOT/'core/src/main/java/com/nice/mm/core/feature/MessageBubbleSettings.java').read_text())
    assert len(expected)==14 and actual==expected
    print('PASS source-identical 14 slot tuples, four image-rule functions and full Drawable body (branding only); decode ownership adaptations separately reviewed',flush=True)
    return names

def run(work):
    work.mkdir(parents=True,exist_ok=True)
    core=sorted((ROOT/'core/src/main/java').rglob('*.java'))
    host=ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java'
    image=ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt'
    checks=ROOT/'scripts/fixtures/bubble/BubbleImageChecks.java'
    model_check=ROOT/'core/src/test/java/com/nice/mm/core/MessageBubbleSettingChecks.java'
    android=Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
    libs=Path('/tmp/pl-kotlin-libs')
    stdlib=libs/'kotlin-stdlib-2.4.0.jar'
    inputs=[*core,host,image,checks,model_check,Path(__file__),ROOT/'scripts/bubble_image_fixtures.py',
            ROOT/'scripts/check_home_text_color_source.py',android,*libs.glob('*.jar'),*SOURCE.glob('*.kt')]
    before=fingerprint(inputs)
    unchanged=source_check()
    sdk=work/'sdk';sdk.mkdir(exist_ok=True)
    cp=':'.join(map(str,[sdk,android,stdlib]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(sdk),*map(str,core),str(host),str(model_check)],check=True)
    subprocess.run(['java','-cp',str(sdk),'com.nice.mm.core.MessageBubbleSettingChecks'],check=True)
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
        '-classpath',cp,'-d',str(sdk),str(image)],check=True)
    fixture=work/'platform';fixture.mkdir(exist_ok=True)
    paths=[]
    for name,text in SOURCES.items():
        path=fixture/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    runtime_cp=':'.join(map(str,[fixture,sdk,stdlib,android]))
    subprocess.run(['javac','--release','17','-cp',runtime_cp,'-d',str(fixture),*map(str,paths),str(checks)],check=True)
    subprocess.run(['java','-ea','-cp',runtime_cp,'com.nice.mm.runtime.host.bubble.BubbleImageChecks'],check=True,timeout=45)
    assert before==fingerprint(inputs),'Leaf inputs changed during check'
    (work/'result.json').write_text(json.dumps({'inputHashes':before,'unchangedSourceMethods':unchanged,
        'scope':'partial model/image only; actual Android decoding/NinePatch, lifecycle aliases, registered runtime, archive, UI, ART and performance unverified'},indent=2)+'\n')
    print('PASS current-tree leaf SDK compilation, model/image checks and source/input consistency; not feature completion',flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work',type=Path)
    args=parser.parse_args()
    if args.work:run(args.work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-bubble-leaf-') as path:run(Path(path))
