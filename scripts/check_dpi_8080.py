"""Dual-profile DPI regression; current production with SDK dependencies and native doubles."""
from pathlib import Path
import argparse
import json
import os
import re
import subprocess
from dpi_fixtures import FIXTURES
from dpi_child_fixtures import FIXTURES as CHILD
from dpi_sizing_fixtures import FIXTURES as SIZING

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--manifest', action='store_true',
                        help='Use published production requirements/manifest, including child lifecycle')
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    receipt = json.loads((args.sdk / 'validation.json').read_text())
    sdk = Path(receipt['classes_dir'])
    deps = receipt['dependencies']
    host = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    dpi = [*(host / 'host/dpi').glob('*.java'), *(host / 'features/dpi').glob('*.java')]
    core = list((ROOT / 'core/src/main/java').rglob('*.java'))
    production = args.work / 'production'; production.mkdir()
    def run(command, cwd):
        subprocess.run(list(map(str, command)), check=True, cwd=cwd)
    cp = os.pathsep.join(map(str, [production, sdk, *deps]))
    run(['javac', '--release', '17', '-cp', cp, '-d', production, *core, *dpi], args.work)
    print('PASS current DPI/core SDK/API102 compilation; old SDK only for unchanged dependencies', flush=True)
    mapping = [('BIND="t"', 'BIND="q"'), ('View t(View recycled', 'View q(View recycled'),
               ('0x7f0e15ac', '0x7f0e1594'), ('0x7f0a5ba2', '0x7f0a5a77'),
               ('0x7f0a1633', '0x7f0a164d'), ('0x7f0a49b5', '0x7f0a48fe'),
               ("preference.t(", "preference.q("), ('le5','bf5'),('xc1','sd1'),('af.g','df.g'),('package af;','package df;'),
               ('af/g','df/g'),('ke5','af5'),('th5','ji5'),('uh5','ki5'),('n76','a96'),
               ('ui.w9','ui.y9'),('ui/w9','ui/y9'),('class w9','class y9'),
               (' w9(', ' y9('),('w9.class','y9.class'),('r0.D','r0.C'),
               ('"D"','"C"'),('DisplayMetrics D(', 'DisplayMetrics C(')]
    for profile in ('8078','8080'):
        work = args.work / profile; work.mkdir()
        output = work / 'classes'; output.mkdir()
        sources = {**FIXTURES, **CHILD, **SIZING}
        sources.update({p.name:p.read_text() for p in (ROOT / 'scripts/fixtures/dpi').glob('*.java')
                        if args.manifest or p.stem != 'DpiChildChecks'})
        for name, text in list(sources.items()):
            if profile == '8080':
                for old, new in mapping:
                    name = name.replace(old,new); text = text.replace(old,new)
                if name.endswith('/IconPreference.java'):
                    text = text.replace('X1', 'Y1').replace('W1', 'X1')
                text = text.replace('new w9()', 'new y9()')
                text = text.replace('versionCode=3180', 'versionCode=3220')
                text = text.replace('version==3180', 'version==3220')
                text = text.replace('HostProfile.V8078_3180', 'HostProfile.V8080_3220')
            # These existing tests use the legacy long entrypoint. Exercise explicit capabilities
            # and only replace the DPI definition's admission metadata until its manifest is published.
            text = re.sub(r',\s*3180\)', ', dpiEnvironment())', text)
            if name.endswith('Checks.java'):
                if not args.manifest:
                    text = text.replace('findFirst().orElseThrow();',
                        'findFirst().orElseThrow().withRequirements(FeatureRequirements.required("DPI dual-profile fixture", com.nice.mm.core.host.HostCapability.DPI_ADJUST));')
                text = text.replace('new FeatureBudget(22,22,0,0,0,0,0,0,0,0));',
                    'new FeatureBudget(22,22,0,0,0,0,0,0,0,0)).withRequirements(original.requirements());')
                insertion = '''
    private static com.nice.mm.core.feature.FeatureEnvironment dpiEnvironment() {
        return new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.%s,
            java.util.Set.of(com.nice.mm.core.host.HostCapability.DPI_ADJUST));
    }
''' % ('V8078_3180' if profile == '8078' else 'V8080_3220')
                if args.manifest:
                    insertion = '''
    private static com.nice.mm.core.feature.FeatureEnvironment dpiEnvironment() {
        return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(
            com.nice.mm.core.host.HostProfile.%s);
    }
''' % ('V8078_3180' if profile == '8078' else 'V8080_3220')
                    if name == 'DpiRuntimeChecks.java':
                        insertion += '''
    private static void admission() throws Exception {
        var environment = dpiEnvironment();
        check(environment.supports(com.nice.mm.core.host.HostCapability.DPI_ADJUST), "production DPI capability");
        if (environment.profile() == com.nice.mm.core.host.HostProfile.V8080_3220)
            check(!environment.supports(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS), "8080 has no legacy umbrella");
        var errors = new ArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var registry = registry(services, new Application(), "com.tencent.mm", errors);
            int before = DensityHooks.install;
            var caps = java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class);
            caps.remove(com.nice.mm.core.host.HostCapability.DPI_ADJUST);
            registry.apply(values(true), new FeatureEnvironment(environment.profile(), caps));
            check(registry.states().get(DpiSettings.ID).equals("UNSUPPORTED") && DensityHooks.install == before,
                "missing independent capability refuses before installer");
            registry.apply(values(true), new FeatureEnvironment(com.nice.mm.core.host.HostProfile.UNKNOWN,
                java.util.Set.of(com.nice.mm.core.host.HostCapability.DPI_ADJUST)));
            check(registry.states().get(DpiSettings.ID).equals("UNSUPPORTED") && DensityHooks.install == before,
                "unknown profile refuses before installer");
            check(errors.isEmpty() && DensityHooks.hooks.isEmpty(), "admission allocates no hooks or errors");
            registry.close();
        }
    }
'''
                        text = text.replace('cycles();failures();capacity();processes();coexistence();',
                                            'admission();cycles();failures();capacity();processes();coexistence();')
                pos = text.rfind('}')
                text = text[:pos] + insertion + text[pos:]
            path = work / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text)
        # A profile's native namespace is absent, rather than available as a fallback.
        if profile == '8080':
            for name in sources:
                original = work / name
                mapped = name
                for old,new in mapping: mapped = mapped.replace(old,new)
                assert mapped == name or not original.exists(), name
        java = list(work.rglob('*.java'))
        runtime = [host / 'RuntimeServices.java', *host.glob('Shared*.java'),
                   host / 'host/versions/HostCapabilityManifest.java',
                   host / 'host/versions/v8080/GameEmojiDispatch.java', *dpi]
        if args.manifest:
            runtime.extend([host / 'HostChildRuntime.java', host / 'platform/HostRecoverySignals.java',
                            host / 'config/ConfigConnectionReceiver.java'])
        cp = os.pathsep.join(map(str, [output, production, sdk, *deps]))
        run(['javac', '--release','17','-cp',cp,'-d',output,*core,*runtime,*java], work)
        for test in ('DpiSizingChecks','DpiStartupChecks','DpiRuntimeChecks','DpiXwebChecks'):
            run(['java','-cp',cp,'com.nice.mm.runtime.'+test],work)
        if args.manifest:
            run(['java','-cp',cp,'com.nice.mm.runtime.DpiChildChecks'],work)
        print('PASS DPI profile '+profile+'; fixture boundary, not ART/UI acceptance',flush=True)


if __name__ == '__main__':
    main()
