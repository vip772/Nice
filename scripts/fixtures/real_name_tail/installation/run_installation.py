"""Real RuntimeFeatures/RuntimeServices installation; only platform/native boundary fixtures."""
from pathlib import Path
import importlib.util
import os
import subprocess
import tempfile


def run(root, libs, compiler_jars, compile_only=False, modern=False, candidate=False):
    here = Path(__file__).resolve().parent
    spec = importlib.util.spec_from_file_location('real_tail_native_boundaries', here/'fixture_sources.py')
    boundaries = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(boundaries)
    cache = Path('/root/.gradle/caches')
    def cached(pattern):
        paths = sorted(cache.glob(pattern))
        if not paths:
            raise FileNotFoundError(pattern)
        return paths[0]
    deps = [Path(os.environ.get('ANDROID_JAR', '/usr/lib/android-sdk/platforms/android-36/android.jar')),
            Path(os.environ.get('NICE_API102_JAR', '/tmp/nice-stage2/api102.jar')),
            libs/compiler_jars[0],
            cached('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar'),
            cached('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')]
    java = sorted((root/'core/src/main/java').rglob('*.java'))
    java += sorted((root/'runtime/src/main/java').rglob('*.java'))
    java += sorted((root/'script-engine/src/main/java').rglob('*.java'))
    kotlin = sorted((root/'runtime/src/main/java').rglob('*.kt'))
    host = root/'runtime/src/main/java/com/nice/mm/runtime/host'
    # Recompile genuine Kotlin users against the observable Android text/graphics boundary ABI.
    # Complete SDK production outputs remain separate and are never claimed as ART execution.
    overlay = sorted((host/'realtail').glob('*.kt'))
    overlay += [host/'chatname/ChatNameSurface.kt']
    overlay += sorted((host/'nicknamewidth').glob('*.kt'))
    overlay += [host.parent/'features/realtail/GroupRealNameTailFeature.kt',
                host.parent/'features/membertitle/MemberTitleFeature.kt']
    overlay += [host/'membertitle'/('MemberTitle'+name+'.kt') for name in ('Services','Contract','Rows','BadgeSpan','Directory')]
    checks = sorted(here.glob('*Checks.kt'))
    checks += [root/'runtime/src/test/kotlin/com/nice/mm/runtime/NicknameWidthRuntimeChecks.kt']
    sdk_timeout = int(os.environ.get('NICE_REALTAIL_SDK_TIMEOUT_SECONDS', '900'))
    sdk_heap_mb = int(os.environ.get('NICE_REALTAIL_SDK_HEAP_MB', '768'))
    compiler = ['java',f'-Xmx{sdk_heap_mb}m','-cp',os.pathsep.join(str(libs/name) for name in compiler_jars),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','17']
    retained = os.environ.get('NICE_REALTAIL_WORK')
    def execute(work):
        reuse_sdk = os.environ.get('NICE_REALTAIL_SDK_CLASSES')
        sdk = Path(reuse_sdk) if reuse_sdk else work/'sdk'
        if reuse_sdk:
            if not (sdk/'com/nice/mm/runtime/RuntimeFeatures.class').is_file():
                raise FileNotFoundError('Previously compiled RuntimeFeatures output required')
        else:
            sdk.mkdir()
        fixtures = work/'fixtures'; fixtures.mkdir()
        output = work/'checks'; output.mkdir()
        sdk_cp = os.pathsep.join(map(str, [sdk,*deps]))
        if reuse_sdk:
            print(f'Reuse SDK outputs for fixture iteration only: {sdk}; no current-tree SDK compilation claimed',flush=True)
        else:
            print(f'Compile actual registration dependency graph: {len(java)} Java + {len(kotlin)} Kotlin (no app/Compose)', flush=True)
            subprocess.run([*compiler,'-classpath',sdk_cp,'-d',str(sdk),*map(str,kotlin+java)],check=True,timeout=sdk_timeout)
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-cp',sdk_cp,'-d',str(sdk),*map(str,java)],check=True,timeout=180)
        generated = []
        for name,text in boundaries.sources(root, modern).items():
            target = fixtures/name; target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text,encoding='utf-8');generated.append(target)
        cp = os.pathsep.join(map(str,[output,sdk,*deps]))
        if reuse_sdk:
            # These Java callers now use profile-aware Kotlin signatures absent from the earlier SDK.
            prerequisites = [host/'groupbar/GroupBarPicker.kt', host/'swipe/SwipeTargets.kt']
            subprocess.run([*compiler,'-Xfriend-paths='+str(sdk),'-classpath',cp,'-d',str(output),
                            *map(str,prerequisites+java)],check=True,timeout=120)
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-cp',cp,'-d',str(output),*map(str,java)],check=True,timeout=180)
        platform_java = [path for path in generated if path.suffix=='.java']
        platform_java += sorted((here/'android/os').glob('*.java'))
        subprocess.run(['javac','--release','17','-encoding','UTF-8','-cp',cp,'-d',str(output),*map(str,platform_java)],check=True,timeout=120)
        subprocess.run([*compiler,'-Xfriend-paths='+str(sdk),'-classpath',cp,'-d',str(output),*map(str,overlay+[path for path in generated if path.suffix=='.kt'])],check=True,timeout=120)
        harness = [here/'Api102Driver.java',here/'RealTailInstallationHarness.java']
        subprocess.run(['javac','--release','17','-encoding','UTF-8','-cp',cp,'-d',str(output),*map(str,harness)],check=True,timeout=120)
        selected_checks = []
        for path in checks:
            if modern:
                source = fixtures/path.name
                source.write_text(boundaries.modern_abi(path.read_text()))
                path = source
            selected_checks.append(path)
        subprocess.run([*compiler,'-classpath',cp,'-d',str(output),*map(str,selected_checks)],check=True,timeout=120)
        print('PASS installation fixtures compiled against genuine production registration output; behavior not yet run' if reuse_sdk else 'PASS actual production registration graph and installation fixtures compiled; behavior not yet run',flush=True)
        if not compile_only:
            options = ['java','-ea','-Dnice.realtail.modern='+str(modern).lower(),
                       '-Dnice.realtail.candidate='+str(candidate).lower(),'-cp',cp]
            for suite in ('RealTailInstallationChecksKt', 'RealTailLifecycleFaultChecksKt'):
                subprocess.run([*options,'-Dnice.realtail.files='+str(work/suite),
                                'com.nice.mm.runtime.'+suite],check=True,timeout=120)
    if retained:
        work = Path(retained)
        work.mkdir(parents=True,exist_ok=False)
        print('Retain installation outputs at',work,flush=True)
        execute(work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-real-tail-installation-') as tmp:
            execute(Path(tmp))
