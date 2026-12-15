"""Run the real rename lane, directory and installer for both reviewed profiles.
Native sending and WCDB remain explicit fixture boundaries; link callbacks have a separate suite.
"""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ns = {'__file__': str(ROOT / 'scripts/check_group_rename.py'), '__name__': 'fixture_import'}
exec(compile((ROOT / 'scripts/check_group_rename.py').read_text(), ns['__file__'], 'exec'), ns)
libs = ns['LIBS']
manifest = '--manifest' in sys.argv
for modern in (False, True):
    with tempfile.TemporaryDirectory(prefix='nice-rename8080-') as temporary:
        out = Path(temporary)
        java = list((ROOT / 'core/src/main/java').rglob('*.java'))
        if manifest:
            java.append(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java')
        kotlin = []
        fixtures = ns['FIXTURES'] | ns['build']() | ns['install_fixtures']()
        if modern:
            fixtures = {name.replace('kh5/f.java', 'ai5/h.java').replace('kh5/b0.java', 'ai5/d0.java'):
                text.replace('package kh5;', 'package ai5;').replace('class f ', 'class h ')
                    .replace('class b0 ', 'class d0 ').replace('final f b=new f()', 'final h b=new h()')
                    .replace('kh5.b0', 'ai5.d0') for name, text in fixtures.items()}
            fixtures['com/nice/mm/core/RenameHarness.java'] = fixtures['com/nice/mm/core/RenameHarness.java'].replace(
                'registry.apply(values,3180L);', 'registry.apply(values,new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,Set.of(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)));')
            fixtures['com/nice/mm/core/RenameHarness.java'] = fixtures['com/nice/mm/core/RenameHarness.java'].replace(
                '.findFirst().orElseThrow();', '.findFirst().orElseThrow().withRequirements(FeatureRequirements.required("3220 rename business fixture",com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR));')
        if manifest:
            fixtures['com/nice/mm/core/RenameHarness.java'] = fixtures['com/nice/mm/core/RenameHarness.java'].replace(
                '.withRequirements(FeatureRequirements.required("3220 rename business fixture",com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))', '')
            fixtures['com/nice/mm/core/RenameHarness.java'] = fixtures['com/nice/mm/core/RenameHarness.java'].replace(
                'new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,Set.of(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))',
                'com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)')
        for name, text in fixtures.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            (java if path.suffix == '.java' else kotlin).append(path)
        subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(out), *map(str, java)], check=True, timeout=120)
        production = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/grouprename'
        kotlin += [production / name for name in ('GroupRenameResources.kt', 'GroupRenameText.kt', 'GroupRenameDirectory.kt', 'GroupRenameMonitorServices.kt')]
        for source in sorted((ROOT / 'scripts/fixtures/grouprename').glob('*.kt')):
            text = source.read_text()
            if modern:
                text = text.replace('GroupRenameDirectory(host)', 'GroupRenameDirectory(host, com.nice.mm.core.host.HostProfile.V8080_3220)')
                text = text.replace('registry.apply(values, 3180L)', 'registry.apply(values, FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220, setOf(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)))')
                text = text.replace('FeatureDefinitions.all().first { it.id() == S.ID }', 'FeatureDefinitions.all().first { it.id() == S.ID }.withRequirements(FeatureRequirements.required("3220 rename business fixture", com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))')
            if manifest:
                text = text.replace('.withRequirements(FeatureRequirements.required("3220 rename business fixture", com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))', '')
                text = text.replace('FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220, setOf(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))',
                    'com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)')
            path = out / 'checks' / source.name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            kotlin.append(path)
        compiler = ['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
        cp = ':'.join(map(str, [out, libs / 'kotlin-stdlib-2.4.0.jar']))
        subprocess.run([*compiler, '-classpath', cp, '-d', str(out), *map(str, kotlin)], check=True, timeout=120)
        subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.host.grouprename.GroupRenameRuntimeChecksKt'], check=True, timeout=60)
        print('PASS', ('3220 real published capability manifest' if manifest else '3220 explicit dedicated capability') if modern else '3180 retained installer and directory', flush=True)
