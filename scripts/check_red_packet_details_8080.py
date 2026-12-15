"""Current-source dual-profile detail regression overlay; explicit ABI doubles, no APK/ART claim."""
import json
import subprocess
import tempfile
from pathlib import Path
from red_packet_details_fixtures import FIXTURES

ROOT = Path(__file__).resolve().parents[1]
receipt = json.loads(Path('/tmp/nice-wechat8080-sdk-final/validation.json').read_text())
classes = Path(receipt['classes_dir'])
deps = [Path(p) for p in receipt['dependencies']]
libs = Path('/tmp/pl-kotlin-libs')
original = (ROOT / 'scripts/fixtures/redpacketdetails/RedPacketDetailsChecks.java').read_text()
for profile in ('8078', '8080'):
    with tempfile.TemporaryDirectory(prefix='nice-details-' + profile + '-') as temporary:
        out = Path(temporary)
        cp = ':'.join(map(str, [out, classes, Path('/tmp/join-json-20240303.jar'), *deps]))
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(out),
                        *map(str, (ROOT / 'core/src/main/java').rglob('*.java'))], check=True)
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(out),
                        *map(str, (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/redpacketdetails').glob('*.kt'))], check=True)
        runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(out),
                        str(runtime / 'features/redpacketdetails/RedPacketDetailsFeature.java'),
                        str(runtime / 'host/versions/HostCapabilityManifest.java'),
                        str(runtime / 'SharedRedPacketSceneTargets.java')], check=True)
        fixtures = dict(FIXTURES)
        fixtures['android/app/Application.java'] = '''package android.app;public class Application extends android.content.Context {
            public ClassLoader getClassLoader(){return com.nice.mm.runtime.host.HostEnvironment.loader;}}'''
        text = original
        if profile == '8080':
            fixtures = {name.replace('vv5/', 'qw5/'): value.replace('vv5', 'qw5').replace('2131379870', str(0x7f0a45ee))
                        for name, value in fixtures.items()}
            fixtures['qw5/s0.java'] = fixtures['qw5/s0.java'].replace('View s(int id)', 'View p(int id)').replace('s0 v(int id', 's0 u(int id')
            text = text.replace('vv5', 'qw5').replace('2131379870', str(0x7f0a45ee))
            text = text.replace('registry.apply(values,3180)', 'registry.apply(values,environment())')
            # 3220 intentionally requires all four exact targets rather than 3180 partial DEX fallback.
            text = text.replace('viewFallbacks();fallback();', 'viewFallbacks();contracts();')
            text = text.replace('public static void main(String[]args)', '''static FeatureEnvironment environment(){
                return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(
                    com.nice.mm.core.host.HostProfile.V8080_3220);
            }
            static void contracts() throws Exception {
                for(var profile:List.of(com.nice.mm.core.host.HostProfile.V8080_3220,com.nice.mm.core.host.HostProfile.UNKNOWN))try(var s=new Session()){
                    s.values.put(RedPacketDetailsSettings.ENABLED.id(),true);
                    s.registry.apply(s.values,new FeatureEnvironment(profile, profile==com.nice.mm.core.host.HostProfile.UNKNOWN?
                        Set.of(com.nice.mm.core.host.HostCapability.values()):Set.of(com.nice.mm.core.host.HostCapability.DEX)));
                    check(s.context==null && DensityHooks.hooks.isEmpty(),"missing capability/unknown before installation");
                }
                for(String missing:List.of("qw5.s0","com.tencent.mm.plugin.luckymoney.ui.t3","com.tencent.mm.plugin.luckymoney.model.o5",
                        "com.tencent.mm.plugin.luckymoney.model.h6","com.tencent.mm.plugin.luckymoney.model.x5"))try(var s=new Session()){
                    android.app.Application.loader=new ClassLoader(RedPacketDetailsChecks.class.getClassLoader()){
                        protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                            if(name.equals(missing))throw new ClassNotFoundException(name);return super.loadClass(name,resolve);
                        }};
                    s.enable(true);check(!"ENABLED".equals(s.registry.states().get(ID)) && DensityHooks.hooks.isEmpty(),"complete target contract before hook: "+missing);
                    s.enable(false);released(s);
                }finally{android.app.Application.loader=RedPacketDetailsChecks.class.getClassLoader();}
                System.out.println("PASS 3220 missing-cap/UNKNOWN and each missing native contract fail before hooks");
            }
            public static void main(String[]args)''')
            fixtures['android/app/Application.java'] = '''package android.app;public class Application extends android.content.Context {
                public static ClassLoader loader=Application.class.getClassLoader();public ClassLoader getClassLoader(){return loader;}}'''
        fixtures['com/nice/mm/runtime/RedPacketDetailsChecks.java'] = text
        sources = []
        for name, value in fixtures.items():
            path = out / 'fixtures' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(value)
            sources.append(path)
        sources.append(ROOT / 'scripts/fixtures/dpi/DensityHooks.java')
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(out), *map(str, sources)], check=True)
        subprocess.run(['java', '-Xmx256m', '-cp', cp, 'com.nice.mm.runtime.RedPacketDetailsChecks'], check=True, timeout=90)
        print('PASS details ' + profile + ' current core/production source overlay', flush=True)
