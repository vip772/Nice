"""Run only service fault checks, reusing an explicitly named compiled installation graph.

Recompiles current core Java, native/platform boundaries, realtail/shared-surface Kotlin and
this check source. Other production outputs and installation helpers are reused; this is not
a new complete SDK compilation. Each child process retains combined stdout/stderr and its
exit status under --work, including failed and timed-out steps.
"""
from pathlib import Path
import argparse
import importlib.util
import json
import os
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--compiled', type=Path, required=True, help='Prior installation output with checks/ and sdk/')
    parser.add_argument('--work', type=Path, required=True, help='New output directory; must not exist')
    parser.add_argument('--scenario', action='append', default=[], help='Run only the named fault scenario; repeatable')
    args = parser.parse_args()
    here = Path(__file__).resolve().parent
    root = here.parents[3]
    spec = importlib.util.spec_from_file_location('tail_check_compiler', root/'scripts/check_real_name_tail.py')
    settings = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(settings)
    previous = args.compiled.resolve()
    sdk, checks = previous/'sdk', previous/'checks'
    for required in (sdk/'com/nice/mm/runtime/RuntimeFeatures.class',
                     checks/'com/nice/mm/runtime/RealTailInstallationChecksKt.class'):
        if not required.is_file():
            raise FileNotFoundError(required)
    cache = Path('/root/.gradle/caches')
    def cached(pattern):
        paths = sorted(cache.glob(pattern))
        if not paths:
            raise FileNotFoundError(pattern)
        return paths[0]
    dependencies = [Path(os.environ.get('ANDROID_JAR', '/usr/lib/android-sdk/platforms/android-36/android.jar')),
                    Path(os.environ.get('NICE_API102_JAR', '/tmp/nice-stage2/api102.jar')),
                    settings.LIBS/settings.COMPILER_JARS[0],
                    cached('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar'),
                    cached('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')]
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=False)
    output = work/'checks'
    output.mkdir()
    cp = os.pathsep.join(map(str, [output, checks, sdk, *dependencies]))
    core = sorted((root/'core/src/main/java').rglob('*.java'))
    spec = importlib.util.spec_from_file_location('fault_native_boundaries', here/'fixture_sources.py')
    boundaries = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(boundaries)
    fixtures = work/'fixtures'
    fixtures.mkdir()
    generated = []
    for name, text in boundaries.sources(root).items():
        target = fixtures/name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding='utf-8')
        generated.append(target)
    platform_java = [path for path in generated if path.suffix == '.java']
    platform_java += sorted((here/'android/os').glob('*.java'))
    platform_kotlin = [path for path in generated if path.suffix == '.kt']
    host = root/'runtime/src/main/java/com/nice/mm/runtime/host'
    production = sorted((host/'realtail').glob('*.kt')) + [host/'chatname/ChatNameSurface.kt']
    check = here/'RealTailLifecycleFaultChecks.kt'
    compiler_cp = os.pathsep.join(str(settings.LIBS/name) for name in settings.COMPILER_JARS)
    result_path = work/'result.json'
    results = {'reused_installation_graph': str(previous), 'full_sdk_compilation': False,
               'current_core_java_count': len(core), 'current_production_kotlin_count': len(production),
               'current_boundary_java_count': len(platform_java), 'current_boundary_kotlin_count': len(platform_kotlin),
               'scenarios': args.scenario or ['cancel', 'unhook', 'restoration', 'worker', 'account', 'database', 'capacity'],
               'steps': []}
    def record():
        result_path.write_text(json.dumps(results, indent=2)+'\n', encoding='utf-8')
    def execute(name, command):
        log = work/(name+'.log')
        print(f'Run {name}; retained output: {log}', flush=True)
        try:
            result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                    text=True, timeout=120)
        except subprocess.TimeoutExpired as failure:
            captured = failure.stdout or ''
            if isinstance(captured, bytes):
                captured = captured.decode('utf-8', errors='replace')
            log.write_text(captured, encoding='utf-8')
            results['steps'].append({'name': name, 'log': str(log), 'exit_code': None, 'timed_out': True})
            record()
            raise
        log.write_text(result.stdout, encoding='utf-8')
        results['steps'].append({'name': name, 'log': str(log), 'exit_code': result.returncode, 'timed_out': False})
        record()
        print(result.stdout, end='', flush=True)
        print(f'{name} exit code: {result.returncode}', flush=True)
        result.check_returncode()
    record()
    print(f'Reuse prior installation dependency graph: {previous}; NOT a new full SDK compilation', flush=True)
    print(f'Compile current {len(core)} core Java, {len(platform_java)} Java/{len(platform_kotlin)} Kotlin boundaries, '
          f'{len(production)} genuine Kotlin overlays and lifecycle-fault checks', flush=True)
    execute('compile-core', ['javac', '--release', '17', '-encoding', 'UTF-8', '-Xlint:all', '-Werror',
                            '-cp', cp, '-d', str(output), *map(str, core)])
    execute('compile-boundaries', ['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', cp,
                                  '-d', str(output), *map(str, platform_java)])
    execute('compile-faults', ['java', '-Xmx512m', '-cp', compiler_cp,
                              'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect',
                              '-jvm-target', '17', '-Xfriend-paths='+str(checks)+','+str(sdk),
                              '-classpath', cp, '-d', str(output),
                              *map(str, production + platform_kotlin), str(check)])
    execute('faults', ['java', '-Dnice.realtail.files='+str(work/'account-files'), '-cp', cp,
                      'com.nice.mm.runtime.RealTailLifecycleFaultChecksKt', *args.scenario])
    print(f'Retained process results: {result_path}', flush=True)


if __name__ == '__main__':
    main()
