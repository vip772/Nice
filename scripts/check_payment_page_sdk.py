"""SDK/Compose compiler check of real payment page and SettingsModel, without Gradle/APK."""
from pathlib import Path
import subprocess, tempfile, zipfile, re, os, contextlib, json
root=Path(__file__).resolve().parents[1]
cache=Path('/root/.gradle/caches')
libs=Path('/tmp/pl-kotlin-libs')
destination=os.environ.get('NICE_SDK_OUTPUT')
if destination: Path(destination).mkdir(parents=True, exist_ok=False)
with (contextlib.nullcontext(destination) if destination else tempfile.TemporaryDirectory(prefix='nice-payment-page-')) as tmp:
 out=Path(tmp); deps=[]
 for group in ['androidx.lifecycle','androidx.annotation','androidx.savedstate','org.jetbrains.kotlinx','androidx.collection','org.jetbrains']:
  deps.extend((cache/'modules-2/files-2.1'/group).glob('*/*/*/*.jar'))
 for aar in Path('/tmp/nice-compose-deps').glob('*.aar'):
  target=out/(aar.stem+'.jar')
  with zipfile.ZipFile(aar) as archive: target.write_bytes(archive.read('classes.jar'))
  deps.insert(0, target)
 deps.extend(cache.glob('9.7.0/transforms/*/transformed/*/jars/classes.jar'))
 deps.extend([Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),Path('/tmp/nice-stage2/api102.jar'),libs/'kotlin-stdlib-2.4.0.jar'])
 deps.extend(cache.glob('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/*/*/*.jar'))
 cp=':'.join(map(str,[out,*deps]))
 metadata=(root/'app/build.gradle.kts').read_text()
 version=re.search(r'versionName.*?([0-9]+[.][0-9]+[.][0-9]+)',metadata).group(1)
 code=re.search(r'versionCode.*?([0-9]+)',metadata).group(1)
 generated=out/'BuildConfig.java'
 generated.write_text('package com.nice.mm;public final class BuildConfig {public static final String VERSION_NAME='+chr(34)+version+chr(34)+';public static final int VERSION_CODE='+code+';public static final String APPLICATION_ID='+chr(34)+'com.nice.mm'+chr(34)+';}')
 java=[*list((root/'core/src/main/java').rglob('*.java')),*list((root/'runtime/src/main/java').rglob('*.java'))]
 java.extend((root/'script-engine/src/main/java').rglob('*.java'))
 kotlin=list((root/'runtime/src/main/java').rglob('*.kt'))
 app=[*list((root/'app/src/main/java').rglob('*.kt'))]
 app_java=[generated,*list((root/'app/src/main/java').rglob('*.java'))]
 inputs={p: p.read_bytes() for p in java+kotlin+app+app_java if p != generated}
 plugin=list(cache.glob('modules-2/files-2.1/org.jetbrains.kotlin/kotlin-compose-compiler-plugin-embeddable/2.4.0/*/*.jar'))[0]
 compiler=['java','-Xmx768m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17']
 # Runtime has no Compose dependency. Compile each real module in dependency order so the
 # UI check does not retain the entire runtime IR alongside the app's Compose IR.
 runtime=out/'runtime'; runtime.mkdir()
 runtime_cp=':'.join(map(str,[runtime,*deps]))
 subprocess.run([*compiler,'-classpath',runtime_cp,'-d',str(runtime),*map(str,kotlin+java)],check=True)
 subprocess.run(['javac','--release','17','-cp',runtime_cp,'-d',str(runtime),*map(str,java)],check=True)
 ui=out/'ui'; ui.mkdir()
 app_cp=':'.join(map(str,[ui,runtime,*deps]))
 subprocess.run([*compiler,'-Xplugin='+str(plugin),'-classpath',app_cp,'-d',str(ui),*map(str,app+app_java)],check=True)
 subprocess.run(['javac','--release','17','-cp',app_cp,'-d',str(ui),*map(str,app_java)],check=True)
 changed=[str(p.relative_to(root)) for p, data in inputs.items() if not p.exists() or p.read_bytes()!=data]
 if changed: raise RuntimeError('Compilation inputs changed: '+str(changed))
 (out/'validation.json').write_text(json.dumps({'inputs':sorted(str(p.relative_to(root)) for p in inputs),'dependencies':list(map(str,deps)),'changed_inputs':changed,'boundary':'SDK/API102/Compose compilation only, no Android/R8 or device acceptance'},indent=2)+'\n')
print('PASS real SettingsModel and all setting UI/routes SDK/Compose compiler; no Gradle/APK/R8')