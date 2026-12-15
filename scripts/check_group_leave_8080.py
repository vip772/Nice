"""Real group-leave coordinator lifecycle on retained and current profile ABIs.
Child database/notice/reply adapters are explicit doubles; URI/native notice have separate suites.
"""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
source = (ROOT / 'scripts/check_group_leave_installer.py').read_text()
ns = {'__file__': str(ROOT / 'scripts/check_group_leave_installer.py')}
exec(compile(source[:source.index('with tempfile.TemporaryDirectory(')], ns['__file__'], 'exec'), ns)
manifest = '--manifest' in sys.argv
if manifest:
    ns['sources'].append(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java')
for modern in (False, True):
    fixtures = dict(ns['FIXTURES'])
    # A deferred owner requires its normal cleanup retry after the worker really exits.
    # Keep the release assertions; do not make fixture scheduling part of the contract.
    driver = 'com/nice/mm/core/InstallerChecks.java'
    fixtures[driver] = fixtures[driver].replace(
        'r.apply(values(false,false,false),3180L);s.awaitIdle();',
        'r.apply(values(false,false,false),3180L);s.awaitIdle();r.apply(values(false,false,false),3180L);')
    fixtures[driver] = fixtures[driver].replace('"combination cleanup "+mask', '"combination cleanup "+mask+" state="+r.states()+" usage="+s.usage()+" errors="+e')
    if modern:
        fixtures = {name.replace('/storage/e9.java', '/storage/f9.java'):
            text.replace('com.tencent.mm.storage.e9', 'com.tencent.mm.storage.f9').replace('class e9 ', 'class f9 ')
            for name, text in fixtures.items()}
        name = 'com/nice/mm/core/InstallerChecks.java'
        text = fixtures[name]
        text = text.replace('.findFirst().orElseThrow();', '.findFirst().orElseThrow().withRequirements(FeatureRequirements.required("3220 leave business fixture",HostCapability.GROUP_LEAVE_MONITOR));')
        text = text.replace('3180L', 'new FeatureEnvironment(HostProfile.V8080_3220,Set.of(HostCapability.GROUP_LEAVE_MONITOR))')
        if manifest:
            text = text.replace('.withRequirements(FeatureRequirements.required("3220 leave business fixture",HostCapability.GROUP_LEAVE_MONITOR))', '')
            text = text.replace('new FeatureEnvironment(HostProfile.V8080_3220,Set.of(HostCapability.GROUP_LEAVE_MONITOR))',
                'com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(HostProfile.V8080_3220)')
        fixtures[name] = text
    with tempfile.TemporaryDirectory(prefix='nice-group-leave8080-') as temp:
        out = Path(temp)
        paths = []
        for name, text in fixtures.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        subprocess.run(['javac', '--release', '17', '-sourcepath', '', '-d', str(out),
            *map(str, ns['sources']), *map(str, paths)], check=True, timeout=120)
        subprocess.run(['java', '-cp', str(out), 'com.nice.mm.core.InstallerChecks'], check=True, timeout=90)
        print('PASS', ('3220 real published capability manifest' if manifest else '3220 explicit dedicated capability') if modern else '3180 retained coordinator', flush=True)
