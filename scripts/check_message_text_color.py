"""Run the production text-colour installer using the message SDK/host fixture graph.
Platform colour/shader behaviour is explicit JVM emulation, never Android pixel acceptance.
"""
from pathlib import Path
import argparse, os, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[1]

def run(work, reuse):
    if not reuse:
        subprocess.run(['python3', str(ROOT/'scripts/check_message_details.py')], check=True,
                       env=dict(os.environ, NICE_MESSAGE_WORK=str(work)))
    sdk = work/'sdk'
    assert sdk.is_dir(), 'Run the message SDK graph first'
    fixtures = work/'fixtures'
    extra = work/'textcolor'
    extra.mkdir(exist_ok=True)
    deps = [sdk, Path('/tmp/nice-stage2/api102.jar'),
            Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar'),
            Path('/usr/lib/android-sdk/platforms/android-36/android.jar')]
    sources = {}
    for p in (ROOT/'scripts/fixtures/textcolor/platform').rglob('*.java'):
        sources[p.relative_to(ROOT/'scripts/fixtures/textcolor/platform').as_posix()] = p.read_text()
    text = (fixtures/'android/widget/TextView.java').read_text()
    text = text.replace('public int getCurrentTextColor(){return 0;}',
                        'public int getCurrentTextColor(){return colors.getDefaultColor();}')
    text = text.replace('private android.content.res.ColorStateList colors;',
                        'private android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0xff123456);'
                        'private android.content.res.ColorStateList links=android.content.res.ColorStateList.valueOf(0xff112244);'
                        'public android.content.res.ColorStateList getLinkTextColors(){return links;}'
                        'public void setLinkTextColor(int value){setLinkTextColor(android.content.res.ColorStateList.valueOf(value));}'
                        'public void setLinkTextColor(android.content.res.ColorStateList value){links=value;paint.linkColor=value.getDefaultColor();}')
    sources['android/widget/TextView.java'] = text
    text = (fixtures/'android/view/View.java').read_text().replace('public void setLongClickable(boolean value){}',
        'public void getLocationOnScreen(int[] xy){xy[0]=left;xy[1]=top;}public void setLongClickable(boolean value){}')
    sources['android/view/View.java'] = text
    paths=[]
    for name,text in sources.items():
        path=extra/'src'/name; path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    # Compile the actual current colour runtime even when reusing the base message graph.
    # Internal reviewed message APIs remain visible through the SDK module's friend path.
    libs = Path('/tmp/pl-kotlin-libs')
    cp = ':'.join(map(str,deps))
    production = sorted((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/textcolor').glob('*.kt'))
    production += sorted((ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/textcolor').glob('*.kt'))
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect',
                    '-jvm-target','17','-Xfriend-paths='+str(sdk),'-classpath',cp,'-d',str(extra),
                    *map(str,production)],check=True)
    paths.extend((ROOT/'scripts/fixtures/textcolor').glob('*.java'))
    cp=':'.join(map(str,[extra,work,*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(extra),*map(str,paths)],check=True)
    subprocess.run(['java','-cp',str(extra)+':/tmp/join-json-20240303.jar:'+cp,
                    'com.nice.mm.runtime.MessageTextColorChecks'],check=True,timeout=90)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--reuse-message-work',type=Path,help='Reuse the same-session message graph after SDK compilation; caller must verify production inputs have not changed')
    args=parser.parse_args()
    if args.reuse_message_work: run(args.reuse_message_work,True)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-textcolor-') as temp: run(Path(temp),False)
