"""Offline Maven graph regressions for home-bar dependency checks; no Gradle or compilation."""
from __future__ import annotations

import argparse
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--module', type=Path, default=ROOT / 'scripts/check_home_bar_ui.py',
                    help='Use an older resolver source for a negative comparison')
options = parser.parse_args()
spec = importlib.util.spec_from_file_location('home_bar_resolver_under_test', options.module)
resolver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(resolver)

COMPOSE = [('androidx.compose.material3', 'material3'),
           ('androidx.compose.material', 'material-icons-extended'),
           ('androidx.compose.ui', 'ui'), ('androidx.compose.foundation', 'foundation')]


def requirement(group, artifact, version=None):
    result = {'group': group, 'module': artifact}
    if version is not None:
        result['version'] = version if isinstance(version, dict) else {'requires': version}
    return result


class ResolverChecks(unittest.TestCase):
    def resolve_graph(self, entry_dependencies=(), nodes=None, kgp='2.4.20'):
        """Publish a small independent Maven repository and exercise the real resolver end-to-end."""
        with tempfile.TemporaryDirectory(prefix='nice-resolver-check-') as temporary:
            root = Path(temporary)
            cache = root / 'maven'
            for module in ('app', 'runtime'):
                (root / module).mkdir()
            (root / 'app/build.gradle.kts').write_text(
                'implementation(platform("androidx.compose:compose-bom:2026.09.00"))\n'
                'implementation("tests:entry:1.0.0")\n')
            (root / 'runtime/build.gradle.kts').write_text('')
            (root / 'build.gradle.kts').write_text(
                f'classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:{kgp}")\n'
                'id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"\n')
            graph = {(group, artifact, '1.0.0'): {} for group, artifact in COMPOSE}
            for artifact in ('kotlin-stdlib', 'kotlin-compiler-embeddable',
                             'kotlin-compose-compiler-plugin-embeddable'):
                graph[('org.jetbrains.kotlin', artifact, '2.4.20')] = {}
            graph['tests', 'entry', '1.0.0'] = {'dependencies': list(entry_dependencies)}
            graph.update(nodes or {})
            requested = []

            def fetch(group, artifact, version, suffix, optional=False):
                requested.append((group, artifact, version, suffix))
                path = cache / group.replace('.', '/') / artifact / version / (artifact + '-' + version + suffix)
                path.parent.mkdir(parents=True, exist_ok=True)
                if (group, artifact) == ('androidx.compose', 'compose-bom'):
                    deps = ''.join('<dependency><groupId>' + g + '</groupId><artifactId>' + a
                                   + '</artifactId><version>1.0.0</version></dependency>' for g, a in COMPOSE)
                    path.write_text('<project xmlns="http://maven.apache.org/POM/4.0.0">'
                                    '<dependencyManagement><dependencies>' + deps
                                    + '</dependencies></dependencyManagement></project>')
                elif suffix == '.pom':
                    self.assertIn((group, artifact, version), graph,
                                  'A constraint must not introduce an otherwise unused module')
                    path.write_text(graph[group, artifact, version].get(
                        'pom', '<project><!-- do_not_remove: published-with-gradle-metadata --></project>'))
                elif suffix == '.module':
                    self.assertIn((group, artifact, version), graph,
                                  'A constraint must not introduce an otherwise unused module')
                    variant = {'name': 'runtimeElements', 'attributes': {
                        'org.gradle.category': 'library', 'org.gradle.usage': 'java-runtime',
                        'org.jetbrains.kotlin.platform.type': 'jvm'},
                        'files': [{'url': artifact + '-' + version + '.jar'}]}
                    variant.update(graph[group, artifact, version])
                    path.write_text(json.dumps({'variants': [variant]}))
                elif suffix == '.jar':
                    path.write_bytes((group + ':' + artifact + ':' + version).encode())
                else:
                    self.fail(f'Unexpected repository access: {path}')
                return path

            with patch.object(resolver, 'ROOT', root), patch.object(resolver, 'CACHE', cache), \
                    patch.object(resolver, 'fetch', fetch):
                _, lock = resolver.resolve()
            selected = {(':'.join(Path(row['path']).parts[:-3]) + ':' + Path(row['path']).parts[-3]):
                        Path(row['path']).parts[-2] for row in lock}
            return selected, requested

    def test_normal_bom_and_kgp_requests_never_downgrade_higher_dependencies(self):
        selected, _ = self.resolve_graph([
            requirement('androidx.compose.ui', 'ui', '2.0.0'),
            requirement('org.jetbrains.kotlin', 'kotlin-stdlib', '2.5.0')], {
                ('androidx.compose.ui', 'ui', '2.0.0'): {},
                ('org.jetbrains.kotlin', 'kotlin-stdlib', '2.5.0'): {}})
        self.assertEqual(selected['androidx:compose:ui:ui'], '2.0.0')
        self.assertEqual(selected['org:jetbrains:kotlin:kotlin-stdlib'], '2.5.0')

    def test_late_atomic_constraint_upgrades_an_already_selected_module_only(self):
        selected, calls = self.resolve_graph([
            requirement('tests', 'legacy', '1.0.0'), requirement('tests', 'aligner', '2.0.0')], {
                ('tests', 'legacy', '1.0.0'): {}, ('tests', 'legacy', '2.0.0'): {},
                ('tests', 'aligner', '2.0.0'): {'dependencyConstraints': [
                    requirement('tests', 'legacy', '2.0.0'),
                    requirement('tests', 'unused', '99.0.0')]}})
        self.assertEqual(selected['tests:legacy'], '2.0.0')
        self.assertFalse(any(artifact == 'unused' for _, artifact, _, _ in calls))
        self.assertFalse(any(artifact == 'legacy' and version == '1.0.0' and suffix == '.jar'
                             for _, artifact, version, suffix in calls))

    def test_conflicting_constraints_on_unused_modules_do_not_affect_the_graph(self):
        selected, calls = self.resolve_graph([
            requirement('tests', 'aligner-a', '1.0.0'), requirement('tests', 'aligner-b', '1.0.0')], {
                ('tests', 'aligner-a', '1.0.0'): {'dependencyConstraints': [
                    requirement('tests', 'unused', {'strictly': '1.0.0'})]},
                ('tests', 'aligner-b', '1.0.0'): {'dependencyConstraints': [
                    requirement('tests', 'unused', {'strictly': '2.0.0'})]}})
        self.assertNotIn('tests:unused', selected)
        self.assertFalse(any(artifact == 'unused' for _, artifact, _, _ in calls))

    def test_versionless_dependency_receives_later_atomic_constraint(self):
        selected, _ = self.resolve_graph([
            requirement('tests', 'legacy'), requirement('tests', 'aligner', '2.0.0')], {
                ('tests', 'legacy', '2.0.0'): {},
                ('tests', 'aligner', '2.0.0'): {'dependencyConstraints': [
                    requirement('tests', 'legacy', '2.0.0')]}})
        self.assertEqual(selected['tests:legacy'], '2.0.0')

    def test_strict_conflict_rejects_instead_of_silently_selecting_a_version(self):
        with self.assertRaisesRegex(RuntimeError, 'Strict Maven version conflict'):
            self.resolve_graph([
                requirement('tests', 'legacy', '3.0.0'), requirement('tests', 'aligner', '2.0.0')], {
                    ('tests', 'legacy', '3.0.0'): {},
                    ('tests', 'aligner', '2.0.0'): {'dependencyConstraints': [
                        requirement('tests', 'legacy', {'strictly': '2.0.0'})]}})

    def test_unsupported_range_is_rejected_without_truncating_its_upper_bound(self):
        with self.assertRaisesRegex(RuntimeError, 'Unsupported dynamic Maven version'):
            self.resolve_graph([requirement('tests', 'legacy', '[1.0.0,2.0.0)')])

    def test_pom_only_publication_keeps_dependencies_without_probing_gradle_metadata(self):
        pom = ('<project xmlns="http://maven.apache.org/POM/4.0.0"><dependencies><dependency>'
               '<groupId>org.jetbrains.kotlin</groupId><artifactId>kotlin-stdlib</artifactId>'
               '<version>2.5.0</version></dependency></dependencies></project>')
        selected, calls = self.resolve_graph([requirement('tests', 'pom-only', '1.0.0')], {
            ('tests', 'pom-only', '1.0.0'): {'pom': pom},
            ('org.jetbrains.kotlin', 'kotlin-stdlib', '2.5.0'): {}})
        self.assertEqual(selected['org:jetbrains:kotlin:kotlin-stdlib'], '2.5.0')
        self.assertFalse(any(artifact == 'pom-only' and suffix == '.module'
                             for _, artifact, _, suffix in calls))

    def test_kgp_default_stdlib_and_compose_version_mismatch(self):
        selected, _ = self.resolve_graph()
        self.assertEqual(selected['org:jetbrains:kotlin:kotlin-stdlib'], '2.4.20')
        with self.assertRaisesRegex(RuntimeError, 'explicit KGP version matching'):
            self.resolve_graph(kgp='2.4.10')

    def test_final_release_orders_after_its_prereleases(self):
        self.assertLess(resolver.version_key('1.12.0-rc10'), resolver.version_key('1.12.0'))
        self.assertLess(resolver.version_key('1.12.0-rc2'), resolver.version_key('1.12.0-rc10'))


if __name__ == '__main__':
    unittest.main(argv=[__file__], verbosity=2)
