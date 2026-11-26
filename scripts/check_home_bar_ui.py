"""Resolve the actual home-bar Android dependencies and type-check all app/runtime sources.

Uses Maven metadata and the app BOM, never Gradle or an APK build. Dependencies and SHA-256
receipts stay in a temporary cache; --report-dir can publish the resulting dependency/input lock.
"""
from __future__ import annotations

import argparse
from contextlib import nullcontext
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path('/tmp/nice-homebar-sdk-deps')
REPOS = ('https://dl.google.com/dl/android/maven2/', 'https://repo.maven.apache.org/maven2/')
NS = {'m': 'http://maven.apache.org/POM/4.0.0'}


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fetch(group: str, artifact: str, version: str, suffix: str, optional: bool = False) -> Path | None:
    relative = f'{group.replace(".", "/")}/{artifact}/{version}/{artifact}-{version}{suffix}'
    path = CACHE / relative
    if path.is_file():
        return path
    failures = []
    for repo in (REPOS if group.startswith('androidx.') else tuple(reversed(REPOS))):
        try:
            with urllib.request.urlopen(repo + relative, timeout=40) as response:
                data = response.read()
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            return path
        except urllib.error.HTTPError as failure:
            if failure.code not in (404, 403):
                failures.append(str(failure))
        except (urllib.error.URLError, TimeoutError) as failure:
            failures.append(str(failure))
    if optional and not failures:
        return None
    raise RuntimeError(f'Cannot fetch {relative}: {failures or "not published"}')


def version_key(version: str):
    return tuple((0, int(p)) if p.isdigit() else (1, p) for p in re.split(r'[.\-+]', version))


def resolve() -> tuple[list[Path], list[dict]]:
    metadata = (ROOT / 'app/build.gradle.kts').read_text()
    bom_version = re.search(r'androidx.compose:compose-bom:([^"\s]+)', metadata).group(1)
    kotlin_version = re.search(r'plugin.compose"\) version "([^"]+)', (ROOT / 'build.gradle.kts').read_text()).group(1)
    bom_path = fetch('androidx.compose', 'compose-bom', bom_version, '.pom')
    bom = ET.fromstring(bom_path.read_bytes())
    forced = {}
    for dep in bom.findall('.//m:dependency', NS):
        forced[(dep.findtext('m:groupId', namespaces=NS), dep.findtext('m:artifactId', namespaces=NS))] = dep.findtext('m:version', namespaces=NS)
    for artifact in ('kotlin-stdlib', 'kotlin-stdlib-jdk7', 'kotlin-stdlib-jdk8', 'kotlin-reflect', 'kotlin-script-runtime'):
        forced[('org.jetbrains.kotlin', artifact)] = kotlin_version
    selected = {}
    results = {}
    pending = []
    dependency_metadata = metadata + '\n' + (ROOT / 'runtime/build.gradle.kts').read_text()
    for coordinate in re.findall(r'(?:implementation|compileOnly)\("([^"()]+:[^"()]+:[^"()]+)"\)', dependency_metadata):
        group, artifact, version = coordinate.split(':')
        pending.append((group, artifact, version))
    for group, artifact in [
        ('androidx.compose.material3', 'material3'),
        ('androidx.compose.material', 'material-icons-extended'),
        ('androidx.compose.ui', 'ui'),
        ('androidx.compose.foundation', 'foundation'),
    ]:
        pending.append((group, artifact, forced[(group, artifact)]))
    pending += [('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', kotlin_version),
                ('org.jetbrains.kotlin', 'kotlin-compose-compiler-plugin-embeddable', kotlin_version)]

    while pending:
        group, artifact, version = pending.pop(0)
        if group.startswith('org.jetbrains.compose.'):
            # The app explicitly excludes the Multiplatform wrappers; these point back to the
            # same AndroidX classes. AndroidX dependencies above provide the single BOM version.
            continue
        version = forced.get((group, artifact), version)
        if version.startswith('['):
            version = version.strip('[]').split(',')[0]
        key = (group, artifact)
        if key in selected and version_key(selected[key]) >= version_key(version):
            continue
        selected[key] = version
        module = fetch(group, artifact, version, '.module', optional=True)
        node = None
        if module:
            variants = json.loads(module.read_text()).get('variants', [])
            candidates = []
            for variant in variants:
                attrs = variant.get('attributes', {})
                platform = attrs.get('org.jetbrains.kotlin.platform.type')
                usage = attrs.get('org.gradle.usage')
                env = attrs.get('org.gradle.jvm.environment')
                if attrs.get('org.gradle.category') not in ('library', 'platform', None):
                    continue
                if usage != 'java-runtime':
                    continue
                if platform not in (None, 'androidJvm', 'jvm') or env not in (None, 'android', 'standard-jvm'):
                    continue
                build = attrs.get('com.android.build.api.attributes.BuildTypeAttr')
                if build not in (None, 'release'):
                    continue
                candidates.append(variant)
            candidates.sort(key=lambda item: (
                item.get('attributes', {}).get('org.jetbrains.kotlin.platform.type') == 'androidJvm',
                item.get('attributes', {}).get('org.gradle.jvm.environment') == 'android',
            ), reverse=True)
            if candidates:
                node = candidates[0]
                if 'available-at' in node:
                    target = node['available-at']
                    pending.append((target['group'], target['module'], target['version']))
                    results[key] = []
                    continue
        if node is not None:
            for dep in node.get('dependencies', []):
                requested = dep.get('version', {})
                requested = requested.get('requires') or requested.get('strictly') or requested.get('prefers')
                if requested:
                    pending.append((dep['group'], dep['module'], requested))
            files = []
            for item in node.get('files', []):
                filename = item['url']
                if not filename.endswith(('.jar', '.aar')):
                    continue
                suffix = filename.removeprefix(f'{artifact}-{version}')
                path = fetch(group, artifact, version, suffix)
                if item.get('sha256') and digest(path) != item['sha256']:
                    raise RuntimeError(f'Maven metadata SHA-256 mismatch: {path.name}')
                files.append(path)
            results[key] = files
            continue

        pom_path = fetch(group, artifact, version, '.pom')
        pom = ET.fromstring(pom_path.read_bytes())
        props = {'project.version': version, 'version': version}
        for child in pom.findall('m:properties/*', NS):
            props[child.tag.split('}')[-1]] = child.text
        def text(item, tag, default=None):
            value = item.findtext('m:' + tag, default=default, namespaces=NS)
            if value:
                for name, replacement in props.items():
                    value = value.replace('${' + name + '}', replacement)
            return value
        for dep in pom.findall('m:dependencies/m:dependency', NS):
            if text(dep, 'scope', 'compile') not in ('compile', 'runtime') or text(dep, 'optional') == 'true':
                continue
            dg, da, dv = text(dep, 'groupId'), text(dep, 'artifactId'), text(dep, 'version')
            dv = forced.get((dg, da), dv)
            if not dv or '${' in dv:
                raise RuntimeError(f'Unresolved Maven dependency: {group}:{artifact}:{version} -> {dg}:{da}:{dv}')
            pending.append((dg, da, dv))
        packaging = text(pom, 'packaging', 'jar')
        # OSGi's bundle packaging publishes a normal JVM jar in Maven repositories.
        extension = 'jar' if packaging == 'bundle' else packaging
        results[key] = [] if packaging == 'pom' else [fetch(group, artifact, version, '.' + extension)]

    files = sorted({file for group, artifacts in results.items() for file in artifacts})
    lock = [{'path': str(path.relative_to(CACHE)), 'sha256': digest(path), 'bytes': path.stat().st_size} for path in files]
    lock.append({'path': str(bom_path.relative_to(CACHE)), 'sha256': digest(bom_path), 'bytes': bom_path.stat().st_size})
    return files, lock


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--deps-only', action='store_true')
    parser.add_argument('--report-dir', type=Path, default=Path('/tmp/nice-homebar-ui-validation'))
    parser.add_argument('--classes-dir', type=Path, help='Fresh retained compiler output for production runtime regressions')
    options = parser.parse_args()
    files, lock = resolve()
    options.report_dir.mkdir(parents=True, exist_ok=True)
    (options.report_dir / 'dependencies.json').write_text(json.dumps(lock, indent=2) + '\n')
    if options.deps_only:
        print(f'PASS resolved {len(files)} Android/JVM artifacts; lock: {options.report_dir / "dependencies.json"}')
        return
    if options.classes_dir:
        if options.classes_dir.exists() and any(options.classes_dir.iterdir()):
            parser.error('--classes-dir must be empty; compiled production inputs are never reused')
        options.classes_dir.mkdir(parents=True, exist_ok=True)
    output_scope = nullcontext(str(options.classes_dir)) if options.classes_dir else tempfile.TemporaryDirectory(prefix='nice-homebar-ui-')
    with output_scope as temporary:
        output = Path(temporary)
        deps = []
        for path in files:
            if path.suffix == '.aar':
                target = output / (path.name + '.jar')
                with zipfile.ZipFile(path) as archive:
                    if 'classes.jar' not in archive.namelist():
                        continue
                    target.write_bytes(archive.read('classes.jar'))
                deps.append(target)
            else:
                deps.append(path)
        classes = {}
        for path in deps:
            if 'kotlin-compiler-' in path.name or 'kotlin-compose-compiler-plugin-' in path.name:
                continue
            with zipfile.ZipFile(path) as archive:
                for name in archive.namelist():
                    if name.endswith('.class') and not name.startswith('META-INF/'):
                        if name in classes:
                            raise RuntimeError(f'Duplicate class {name}: {classes[name]} and {path}')
                        classes[name] = path
        sdk = Path(os.environ.get('NICE_ANDROID37_JAR', '/tmp/nice-android37-sdk/android.jar'))
        api = Path('/tmp/nice-stage2/api102.jar')
        if not sdk.is_file() or not api.is_file():
            raise RuntimeError('Missing real Android 37.0 SDK (set NICE_ANDROID37_JAR) or official libxposed API102 jar')
        deps.extend([sdk, api])
        metadata = (ROOT / 'app/build.gradle.kts').read_text()
        version = re.search(r'versionName.*?([0-9]+[.][0-9]+[.][0-9]+)', metadata).group(1)
        code = re.search(r'versionCode.*?([0-9]+)', metadata).group(1)
        generated = output / 'BuildConfig.java'
        generated.write_text('package com.nice.mm; public final class BuildConfig {'
                             f'public static final String VERSION_NAME="{version}";'
                             f'public static final int VERSION_CODE={code};'
                             'public static final String APPLICATION_ID="com.nice.mm";}')
        sources = [generated]
        for module in ('core', 'runtime', 'script-engine', 'app'):
            for suffix in ('*.java', '*.kt'):
                sources.extend(sorted((ROOT / module / 'src/main/java').rglob(suffix)))
        snapshot = {str(path.relative_to(ROOT)): digest(path) for path in sources if path != generated}
        (options.report_dir / 'inputs.json').write_text(json.dumps(snapshot, indent=2) + '\n')
        compiler = [path for path in files if path.suffix == '.jar' and any(name in path.name for name in
                    ('kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-reflect-', 'kotlin-script-runtime-',
                     'kotlin-daemon-embeddable-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
        plugin = next(path for path in files if path.name.startswith('kotlin-compose-compiler-plugin-embeddable-'))
        command = ['java', '-Xmx1024m', '-cp', ':'.join(map(str, compiler)),
                   'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                   '-Xplugin=' + str(plugin), '-classpath', ':'.join(map(str, [output, *deps])),
                   '-d', str(output), *map(str, sources)]
        result = subprocess.run(command)
        java_result = None
        if result.returncode == 0:
            java_result = subprocess.run(['javac', '--release', '17', '-cp', ':'.join(map(str, [output, *deps])),
                                          '-d', str(output), *[str(path) for path in sources if path.suffix == '.java']])
        returncode = result.returncode or (java_result.returncode if java_result else 0)
        changed = [path for path, checksum in snapshot.items() if digest(ROOT / path) != checksum]
        receipt = {'returncode': returncode, 'kotlin_returncode': result.returncode,
                   'java_returncode': java_result.returncode if java_result else None,
                   'input_count': len(snapshot), 'changed_inputs': changed,
                   'dependency_count': len(files), 'duplicate_classes': 0, 'gradle': False, 'apk': False,
                   'scope': 'All app/runtime/core/script-engine Java source symbols and all Kotlin sources; real Android SDK/API102/Compose compiler'}
        (options.report_dir / 'result.json').write_text(json.dumps(receipt, indent=2) + '\n')
        if changed:
            raise RuntimeError('Sources changed during compile: ' + ', '.join(changed))
        if returncode:
            raise SystemExit(returncode)
        print(f'PASS all app/runtime SDK/Compose compilation; {len(snapshot)} unchanged inputs; no duplicate classes; {options.report_dir}')


if __name__ == '__main__':
    main()
