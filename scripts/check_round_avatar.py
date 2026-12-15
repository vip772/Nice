"""Current-source SDK/API102 + real round/custom avatar JVM checks. No Gradle/APK/device UI."""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile
from avatar_runtime_fixtures import production_inputs, build
from check_custom_avatar import hashes, validation_inputs
ROOT = Path(__file__).resolve().parents[1]


def targeted_inputs():
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), runtime / 'RuntimeServices.java',
            *runtime.glob('Shared*.java'), runtime / 'host/versions/HostCapabilityManifest.java']
    kotlin = [p for package in ('host/avatar', 'features/avatar', 'host/roundavatar', 'features/roundavatar')
              for p in (runtime / package).glob('*.kt')]
    scripts = ROOT / 'scripts'
    checks = [scripts / name for name in ('check_round_avatar.py', 'avatar_runtime_fixtures.py',
              'check_custom_avatar.py', 'bubble_image_fixtures.py', 'check_payment_installation_budget.py',
              'check_payment_database_runtime.py', 'check_payment_message_payload.py', 'payment_transfer_installation_fixtures.py')]
    checks.extend(p for group in ('avatar', 'round-avatar', 'message-platform')
                  for p in (scripts / 'fixtures' / group).rglob('*.java'))
    return java, kotlin, checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--reuse-sdk', action='store_true')
    mode.add_argument('--sdk', type=Path, help='Recompile avatar and registry sources against a retained SDK root')
    args = parser.parse_args()
    work = args.work
    work.mkdir(parents=True, exist_ok=True)
    ns = production_inputs()
    java, kotlin, deps, libs = (ns[n] for n in ('java','kotlin','deps','libs'))
    if args.sdk:
        meta = json.loads((args.sdk / 'validation.json').read_text())
        assert meta['result'] == 'PASS' and meta['compiler_result']['returncode'] == 0 and not meta['changed_inputs']
        baseline = Path(meta['classes_dir'])
        deps = [baseline, *map(Path, meta['dependencies'])]
        java, kotlin, checks = targeted_inputs()
    else:
        checks = validation_inputs()
    production = [*java,*kotlin]
    before = hashes(production)
    validation = hashes(checks)
    sdk = work / ('avatar-current' if args.sdk else 'sdk')
    sdk.mkdir(exist_ok=not args.sdk)
    manifest = work / 'sdk-inputs.json'
    cp = ':'.join(map(str, [sdk,*deps]))
    if args.sdk:
        subprocess.run(['javac','--release','17','-cp',cp,'-d',str(sdk),*map(str,java)],check=True)
        subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
                        '-Xfriend-paths='+str(baseline),'-classpath',cp,'-d',str(sdk),*map(str,kotlin)],check=True)
        print(f'PASS targeted SDK/API102 avatar compile: {len(java)} Java + {len(kotlin)} Kotlin; other classes retained', flush=True)
    elif args.reuse_sdk:
        saved = json.loads(manifest.read_text())
        assert saved == before, 'SDK no longer matches working-tree production inputs; compile current sources'
    else:
        subprocess.run(['java','-Xmx512m','-cp',':'.join(map(str,libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
                        '-classpath',cp,'-d',str(sdk),*map(str,kotlin),*map(str,java)],check=True)
        subprocess.run(['javac','--release','17','-cp',cp,'-d',str(sdk),*map(str,java)],check=True)
        assert before == hashes(production), 'Production drift during compilation'
        manifest.write_text(json.dumps(before,indent=2)+'\n')
        print('PASS current complete runtime/core/script SDK/API102 compilation',flush=True)
    output = Path(tempfile.mkdtemp(prefix='round-run-',dir=work))
    fixtures = build(ns['fixtures'])
    fixtures['android/graphics/drawable/Icon.java'] = fixtures['android/graphics/drawable/Icon.java'].replace(
        'public android.graphics.Bitmap bitmap;', 'public android.graphics.Bitmap bitmap;public android.graphics.Bitmap getBitmap(){return bitmap;}')
    # Real Android notification transport is NOT executed. Nested Builder matches SDK ABI.
    fixtures['android/app/Notification.java'] = fixtures['android/app/Notification.java'].replace(
        'public class Notification implements', 'public class Notification implements').replace(
        'public static final String EXTRA_LARGE_ICON=',
        '''public static class Builder {public Builder(android.content.Context c){}public Builder setLargeIcon(android.graphics.Bitmap b){return this;}
           public Builder setLargeIcon(android.graphics.drawable.Icon i){return this;}}
           public static final String EXTRA_LARGE_ICON=''')
    # BaseBundle.get and Bundle.putParcelable share one store on Android. The older
    # fixture separated them; override lookup to preserve that ABI rather than weaken alias checks.
    fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace(
        'private final java.util.Map<String,Object> extra=',
        'public Object get(String key){return extra.containsKey(key)?extra.get(key):super.get(key);}'
        'private final java.util.Map<String,Object> extra=')
    paths=[]
    for name,text in fixtures.items():
        p=output/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(p)
    paths += sorted((ROOT/'scripts/fixtures/avatar').rglob('*.java'))
    paths += sorted((ROOT/'scripts/fixtures/round-avatar').rglob('*.java'))
    classpath=':'.join(map(str,[output,sdk,*deps]))
    subprocess.run(['javac','--release','17','-cp',classpath,'-d',str(output),*map(str,paths)],check=True)
    runtime_cp=':'.join(map(str,[output,Path('/tmp/join-json-20240303.jar'),sdk,*deps]))
    for profile in ('V8078_3180','V8080_3220'):
        for suite in ('RoundAvatarChecks','CustomAvatarChecks'):
            print(f'RUN {profile} {suite}', flush=True)
            subprocess.run(['java','-ea','-Dnice.avatar.profile='+profile,'-Dnice.install.files='+str(output/'files'),
                            '-Dnice.install.source='+str(__file__),'-cp',runtime_cp,
                            'com.nice.mm.runtime.'+suite],check=True,timeout=180)
    if args.sdk:
        java, kotlin, checks = targeted_inputs()
        production = [*java, *kotlin]
    else:
        checks = validation_inputs()
    assert before == hashes(production), 'Production drift during JVM regressions'
    assert validation == hashes(checks), 'Checker/fixture drift during regressions'
    result={'productionInputs':before,'checkInputs':validation,'sdk':str(sdk),'fixtureClasses':str(output),
            'retainedDependencies':str(args.sdk) if args.sdk else None,
            'scope':'actual two installers/registry/services/owners; Android/WeChat/native Hook chain are ABI doubles; not ART, OS delivery, pixels, GC or performance'}
    (work/'round-result.json').write_text(json.dumps(result,indent=2)+'\n')
    print('PASS round/custom real production JVM checks and frozen worktree input hashes',flush=True)
if __name__=='__main__':main()
