"""Check the compatibility matrix against the published manifests and production registry.

JDK 17 only. The binding table is real; the application and business installers are
the same no-op doubles used by check_feature_bindings. No host or device is invoked.
"""
import argparse
from collections import Counter
from pathlib import Path
import subprocess
import tempfile

from check_feature_bindings import CORE, ROOT, RUNTIME_FEATURES, write_stubs


DRIVER = '''package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.function.Consumer;

public final class HostAdmissionChecks implements FeatureResources {
    public TaskOwner tasks(String id, Consumer<Throwable> errors) { throw new AssertionError(); }
    public <K,V> BudgetCache<K,V> cache(String id) { throw new AssertionError(); }
    public AutoCloseable own(String id, AutoCloseable handle) { throw new AssertionError(); }
    public AutoCloseable observe(Executable target, String id, Consumer<Executable> observer) { throw new AssertionError(); }

    private static void checkRefreshes(FeatureRegistry registry, FeatureEnvironment env, Map<String,Object> requested) {
        var all = new HashMap<>(requested);
        for (var d : FeatureDefinitions.all()) for (var key : d.activationSwitches()) all.put(key.id(), true);
        registry.apply(all, env);
        var steady = registry.featureStatuses();
        int count = StubCalls.count();
        for (int i = 0; i < 20; i++) registry.apply(new HashMap<>(all), env);
        if (StubCalls.count() != count || !steady.equals(registry.featureStatuses()))
            throw new AssertionError("Unchanged refresh reinstalled an owner or changed admission");
        for (var d : FeatureDefinitions.all()) {
            if (steady.get(d.id()).availability() == FeatureStatus.Availability.UNSUPPORTED) continue;
            var off = new HashMap<>(all);
            for (var key : d.activationSwitches()) off.put(key.id(), false);
            registry.apply(off, env);
            var states = registry.featureStatuses();
            boolean retained = d.requiresInstallation(off);
            if (states.get(d.id()).installationRequested() != retained ||
                    !states.get(d.id()).runtimeState().equals(retained ? "ENABLED" : "DISABLED"))
                throw new AssertionError("Unexpected close state for " + d.id());
            for (var entry : steady.entrySet()) {
                String id = entry.getKey();
                if (d.id().equals(id)) continue;
                var actual = states.get(id);
                if (VoicePreviewSettings.ID.equals(d.id()) && VoicePlaybackTakeoverSettings.ID.equals(id)) {
                    var expected = new FeatureStatus(entry.getValue().availability(), FeatureController.State.DISABLED,
                            entry.getValue().missingRequired(), entry.getValue().missingOptional(), false);
                    if (!expected.equals(actual)) throw new AssertionError("Preview must retire tap playback: " + actual);
                    if (entry.getValue().lifecycle() == FeatureController.State.ENABLED) count++;
                } else if (!entry.getValue().equals(actual)) {
                    throw new AssertionError(d.id() + " affected " + id);
                }
            }
            registry.apply(all, env);
            if (!retained) count++;
            if (StubCalls.count() != count || !steady.equals(registry.featureStatuses()))
                throw new AssertionError("Unexpected reinstall after toggling " + d.id());
        }
    }
    private static void familyContracts(ConfigSchema schema, FeatureEnvironment baseline, Map<String,Object> all) {
        var candidates = EnumSet.copyOf(baseline.capabilities());
        candidates.remove(HostCapability.LEGACY_CONTRACTS);
        var family = new FeatureEnvironment(baseline.profile(), Set.of(), candidates);
        var attempts = new HashMap<String,Integer>();
        var failures = new ArrayList<Throwable>();
        boolean[] absent = {true};
        try (var registry = new FeatureRegistry(schema, new HostAdmissionChecks(), "com.tencent.mm", failures::add)) {
            for (var d : FeatureDefinitions.all()) registry.register(d, context -> {
                attempts.merge(d.id(), 1, Integer::sum);
                for (var capability : candidates) {
                    boolean declared = d.requirements().contracts().stream().anyMatch(r -> r.capability() == capability);
                    if (context.supports(capability) != declared) throw new AssertionError("contract leaked: " + d.id());
                }
                if (d.id().equals("auto_transfer") && absent[0]) throw new NoSuchMethodException("missing target");
            });
            registry.apply(all, family);
            var states = registry.states();
            if (!"ENABLED".equals(states.get("quick_settings")) || !"FAILED".equals(states.get("auto_transfer"))
                    || failures.size() != 1 || !(failures.get(0) instanceof NoSuchMethodException))
                throw new AssertionError("family failure isolation: " + failures);
            absent[0] = false;
            registry.apply(all, family);
            var restored = registry.states();
            for (var d : FeatureDefinitions.all()) {
                boolean supported = d.requirements().contracts().stream().allMatch(r -> candidates.contains(r.capability()));
                int expected = !supported ? 0 : d.id().equals("auto_transfer") ? 2 : 1;
                if (attempts.getOrDefault(d.id(), 0) != expected ||
                        !(supported ? "ENABLED" : "UNSUPPORTED").equals(restored.get(d.id())))
                    throw new AssertionError("unexpected sibling reinstall or availability: " + d.id());
            }
        }
    }
    public static void main(String[] args) {
        var schema = ConfigSchema.standard();
        var requested = new HashMap<String,Object>(schema.defaults());
        for (var d : FeatureDefinitions.all()) requested.put(d.enabled().id(), true);
        for (var profile : HostProfile.values()) {
            var env = HostCapabilityManifest.environment(profile);
            if (profile.recognized()) familyContracts(schema, env, requested);
            for (var cap : HostCapability.values())
                System.out.println("C|" + profile + "|" + cap + "|" + (env.supports(cap) ? "有" : "无"));
            try (var registry = new FeatureRegistry(schema, new HostAdmissionChecks(), "com.tencent.mm",
                    failure -> { throw new AssertionError(failure); })) {
                RuntimeFeatures.register(registry, new android.app.Application());
                int before = StubCalls.count(), allowed = 0;
                registry.apply(requested, env);
                var statuses = registry.featureStatuses();
                if (statuses.size() != FeatureDefinitions.all().size()) throw new AssertionError("binding count");
                for (var d : FeatureDefinitions.all()) {
                    var status = statuses.get(d.id());
                    var required = new TreeSet<String>();
                    var missing = new TreeSet<String>();
                    for (var r : d.requirements().contracts()) {
                        if (!r.required()) throw new AssertionError("Document optional behavior: " + d.id());
                        required.add(r.capability().name());
                    }
                    for (var cap : status.missingRequired()) missing.add(cap.name());
                    boolean admitted = status.availability() == FeatureStatus.Availability.AVAILABLE;
                    if (!status.installationRequested() || !(admitted ? "ENABLED" : "UNSUPPORTED").equals(status.runtimeState()))
                        throw new AssertionError(profile + " " + d.id() + " " + status);
                    if (admitted) allowed++;
                    System.out.println("F|" + profile + "|" + d.id() + "|" + String.join(", ", required)
                            + "|" + (admitted ? "ALLOW" : "BLOCK") + "|" + String.join(", ", missing)
                            + "|" + d.category() + "|" + d.title());
                }
                if (StubCalls.count() - before != allowed) throw new AssertionError("unexpected installer calls");
                if (profile.recognized()) checkRefreshes(registry, env, requested);
            }
        }
    }
}
'''


def declarations():
    runtime = ROOT / RUNTIME_FEATURES
    with tempfile.TemporaryDirectory(prefix='nice-admission-') as temporary:
        out = Path(temporary)
        driver = out / 'HostAdmissionChecks.java'
        driver.write_text(DRIVER)
        sources = [*CORE.rglob('*.java'), runtime, runtime.parent / 'host/versions/HostCapabilityManifest.java',
                   driver, *write_stubs(out, runtime.read_text())]
        subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', out, *sources], check=True)
        return subprocess.check_output(['java', '-cp', out, 'com.nice.mm.runtime.HostAdmissionChecks'],
                                       text=True, encoding='utf-8').splitlines()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--rows', action='store_true', help='also print the current feature rows and 8080 gaps')
    args = parser.parse_args()
    profiles = ('V8078_3180', 'V8080_3220', 'UNKNOWN')
    features = {p: {} for p in profiles}
    caps = {p: {} for p in profiles}
    for line in declarations():
        kind, profile, key, *values = line.split('|')
        table = (caps if kind == 'C' else features)[profile]
        if key in table:
            raise ValueError(f'duplicate production entry: {profile} {key}')
        table[key] = values
    expected = {}
    for key in caps[profiles[0]]:
        expected[key] = [caps[p][key][0] for p in profiles[:2]]
    for key in features[profiles[0]]:
        old, new = (features[p][key] for p in profiles[:2])
        expected[key] = [new[0], old[1], new[1]]
        if args.rows:
            print(' | '.join([key, *expected[key], new[3], new[4], new[2] or '-']))
    for profile in profiles:
        counts = Counter(v[1] for v in features[profile].values())
        published = sum(v == ['有'] for v in caps[profile].values())
        print(f'{profile}: {published} capabilities; {counts["ALLOW"]} ALLOW / {counts["BLOCK"]} BLOCK')
        if profile == 'UNKNOWN' and (published or counts['ALLOW']):
            raise ValueError('UNKNOWN must not admit features or publish capabilities')
    doc = (ROOT / 'docs/HOST_COMPATIBILITY_MATRIX.md').read_text()
    actual = {}
    for start, end, width in [('## 3. ', '### 3.1 ', 4), ('### 4.1 ', '## 5. ', 5)]:
        section = doc.split(start, 1)[1].split(end, 1)[0]
        rows = [line for line in section.splitlines() if line.startswith('|')]
        for row in rows[2:]:
            cells = [s.strip() for s in row.strip('|').split('|')]
            key = cells[0]
            if len(cells) != width or key in actual or not cells[-1]:
                raise ValueError(f'malformed or duplicate matrix row: {row}')
            if width == 5:
                # Requirements form a set; sorting a list still exposes duplicate entries.
                cells[1] = ', '.join(sorted(cap.strip() for cap in cells[1].split(',')))
            actual[key] = cells[1:-1]
    differences = [f'{key}: expected {expected.get(key)}, documented {actual.get(key)}'
                   for key in sorted(expected.keys() | actual.keys()) if expected.get(key) != actual.get(key)]
    if differences:
        raise SystemExit('\n'.join(differences))
    print(f'PASS: {len(features[profiles[0]])} definitions and bindings, required sets and capability matrix; '
          'family contract scoping and retry isolation; installer doubles only, not device acceptance')


if __name__ == '__main__':
    main()
