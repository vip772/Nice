"""Current production bubble installer/owner/import/archive tests with explicit SDK/host doubles.
No Gradle/APK; the test bitmap decoder, media resolver and native invocation are NOT Android acceptance.
"""
from pathlib import Path
import argparse,hashlib,json,os,subprocess,tempfile
from bubble_runtime_fixtures import build
ROOT=Path(__file__).resolve().parents[1]
def fingerprint():
    paths=[]
    for directory,patterns in [('core/src/main/java',('*.java',)),('runtime/src/main/java',('*.java','*.kt')),('scripts',('*.py','*.java'))]:
        for pattern in patterns: paths+=list((ROOT/directory).rglob(pattern))
    return {str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}
def run(work,reuse):
    before=fingerprint()
    if not reuse:
        subprocess.run(['python3',str(ROOT/'scripts/check_message_details.py')],check=True,env=dict(os.environ,NICE_MESSAGE_WORK=str(work)))
        subprocess.run(['python3',str(ROOT/'scripts/check_message_text_color.py'),'--reuse-message-work',str(work)],check=True)
    assert (work/'sdk').is_dir() and (work/'textcolor').is_dir()
    extra=work/'bubble';extra.mkdir(parents=True,exist_ok=True)
    libs=Path('/tmp/pl-kotlin-libs')
    deps=[work/'sdk',Path('/tmp/nice-stage2/api102.jar'),libs/'kotlin-stdlib-2.4.0.jar',Path('/usr/lib/android-sdk/platforms/android-36/android.jar')]
    # Recompile the modified production consumers, not a model of their implementation.
    sources=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/bubble').glob('*.kt'))
    sources+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/bubble').glob('*.kt'))
    sources+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/textcolor').glob('*.kt'))
    sources+=[ROOT/'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt']
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib','-no-reflect','-jvm-target','17','-Xfriend-paths='+str(work/'sdk'),'-classpath',':'.join(map(str,deps)),'-d',str(extra),*map(str,sources)],check=True)
    paths=[]
    for name,text in build(work).items():
        path=extra/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    paths+=list((ROOT/'scripts/fixtures/bubble/runtime').glob('*.java'))
    cp=':'.join(map(str,[extra,work/'textcolor',work,*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(extra),*map(str,paths)],check=True)
    subprocess.run(['java','-ea','-Dnice.install.files='+str(extra/'files'),'-Dnice.profile.files='+str(extra/'profiles'),
        '-cp',str(extra)+':/tmp/join-json-20240303.jar:'+cp,'com.nice.mm.runtime.MessageBubbleChecks'],check=True,timeout=120)
    assert before==fingerprint(),'Production/check inputs changed during the bubble suite'
    (extra/'result.json').write_text(json.dumps({'inputs':before,'scope':'production code with explicit platform/media/native doubles; not ART/pixels/real decoding/performance'},indent=2)+'\n')
    print('PASS current production bubble graph and no-drift checks; native acceptance remains pending',flush=True)
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--work',type=Path);p.add_argument('--reuse-message-work',type=Path);a=p.parse_args()
    if a.reuse_message_work:run(a.reuse_message_work,True)
    elif a.work:run(a.work,False)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-bubble-') as tmp:run(Path(tmp),False)
