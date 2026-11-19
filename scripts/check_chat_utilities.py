"""Compile production and run four-switch/native-contract regressions. No Gradle/APK/device."""
from pathlib import Path
import ast
import os
import subprocess
import tempfile
from chat_utility_fixtures import extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_forward.py'
body = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef):
        break
    body.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=body, type_ignores=[]), str(source), 'exec'), ns)
fixtures = extend(ns['fixtures'])
java, kotlin, libs, deps = (ns[key] for key in ('java','kotlin','libs','deps'))

def run(work):
    sdk=work/'sdk';sdk.mkdir(exist_ok=True)
    cp=':'.join(map(str,[sdk,*deps]))
    subprocess.run(['java','-Xmx640m','-cp',':'.join(map(str,libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
                    '-classpath',cp,'-d',str(sdk),*map(str,kotlin),*map(str,java)],check=True)
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(sdk),*map(str,java)],check=True)
    paths=[]
    for name,text in fixtures.items():
        target=work/'fixtures'/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text);paths.append(target)
    paths += [root/'runtime/src/test/java/com/nice/mm/runtime'/name for name in ['PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java']]
    for folder in ['balance','message','forward','chatutilities']:
        paths += list((root/'scripts/fixtures'/folder).glob('*.java'))
    paths += list((root/'scripts/fixtures/forward/im').glob('*.java'))
    cp=str(work)+':'+cp
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(work),*map(str,paths)],check=True)
    alias=work/'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix',b'viewitems/if'))
    xml=next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp=f'{xml}:/tmp/join-json-20240303.jar:{cp}'
    for suite in ('ChatUtilityRuntimeChecks', 'ChatLogRepairChecks'):
        subprocess.run(['java','-Dnice.install.source='+str(ns['source']),'-Dnice.install.files='+str(work/'host-files'),
                        '-cp',runtime_cp,'com.nice.mm.runtime.'+suite],check=True,timeout=100)
    print('PASS chat utility production installers and resource lifecycle; Android/native bodies are explicit fixtures')

if os.environ.get('NICE_CHAT_WORK'):
    work=Path(os.environ['NICE_CHAT_WORK']);work.mkdir(parents=True,exist_ok=True);run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-chat-check-') as directory:run(Path(directory))
