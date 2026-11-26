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
    match = re.fullmatch(r'(\d+(?:\.\d+)*)(.*)', version)
    if not match:
        raise RuntimeError(f'Unsupported Maven version: {version}')
    numbers = list(map(int, match.group(1).split('.')))
    while len(numbers) > 1 and numbers[-1] == 0:
        numbers.pop()
    suffix = match.group(2).lower().lstrip('.-+_')
    qualifier = re.match(r'[a-z]+', suffix)
    rank = {'dev': 0, 'snapshot': 0, 'alpha': 1, 'a': 1, 'beta': 2,
            'b': 2, 'rc': 3, 'cr': 3}.get(qualifier.group() if qualifier else '', 4)
    # A final release sorts after its prereleases, including multi-digit rc numbers.
    tail = tuple((0, int(part)) if part.isdigit() else (1, part)
                 for part in re.findall(r'\d+|[a-z]+', suffix))
    return tuple(numbers), rank, tail


def version_requirement(value) -> tuple[str | None, bool]:
    """Support the fixed requirements in this graph; reject unknown rich constraints."""
    strict = False
    if isinstance(value, dict):
        if value.get('rejects') or value.get('rejectAll'):
            raise RuntimeError(f'Unsupported Maven rejection constraint: {value}')
        strict = bool(value.get('strictly'))
        required = value.get('strictly') or value.get('requires')
        if not required and value.get('prefers'):
            raise RuntimeError(f'Unsupported preference-only Maven constraint: {value}')
        value = required
    if not value:
        return None, strict
    if value.startswith('[') and value.endswith(']') and ',' not in value:
        value, strict = value[1:-1], True
    if any(marker in value for marker in ('[', ']', '(', ')', ',', '+', '${')) or value.startswith('latest.'):
        raise RuntimeError(f'Unsupported dynamic Maven version: {value}')
    version_key(value)
    return value, strict


def resolve() -> tuple[list[Path], list[dict]]:
    metadata = (ROOT / 'app/build.gradle.kts').read_text()
    build = (ROOT / 'build.gradle.kts').read_text()
    bom_version = re.search(r'androidx.compose:compose-bom:([^"\s]+)', metadata).group(1)
    kotlin_version = re.search(r'plugin.compose"\) version "([^"]+)', build).group(1)
    kgp_versions = set(re.findall(r'kotlin-gradle-plugin:([^"\s]+)', build))
    if kgp_versions != {kotlin_version}:
        raise RuntimeError('Expected an explicit KGP version matching the Compose compiler; '
                           f'KGP={sorted(kgp_versions)}, Compose={kotlin_version}')
    properties = ROOT / 'gradle.properties'
    if properties.is_file() and re.search(r'^\s*kotlin\.stdlib\.default\.dependency\s*=\s*false\s*$',
                                         properties.read_text(), re.MULTILINE):
        raise RuntimeError('KGP default stdlib dependency is disabled; declare its version explicitly')
    bom_path = fetch('androidx.compose', 'compose-bom', bom_version, '.pom')
    bom = ET.fromstring(bom_path.read_bytes())
    minimums = {}
    for dep in bom.findall('m:dependencyManagement/m:dependencies/m:dependency', NS):
        key = (dep.findtext('m:groupId', namespaces=NS), dep.findtext('m:artifactId', namespaces=NS))
        version, strict = version_requirement(dep.findtext('m:version', namespaces=NS))
        if strict or not version:
            raise RuntimeError(f'Unsupported Compose BOM constraint: {key}')
        minimums[key] = version
    selected = {}
    results = {}
    pending = []
    appeared = set()
    strict_versions = {}

    def check_strict(key, version):
        strict = strict_versions.get(key, set())
        if strict and (len(strict) != 1 or version not in strict):
            raise RuntimeError(f'Strict Maven version conflict: {key}: {sorted(strict)} vs {version}')

    def request(group, artifact, value=None, *, constraint=False):
        if group.startswith('org.jetbrains.compose.'):
            # Preserve the app's exclusions of the Multiplatform Compose wrappers.
            return
        key = (group, artifact)
        version, strict = version_requirement(value)
        if strict:
            strict_versions.setdefault(key, set()).add(version)
        if constraint:
            if version and (key not in minimums or version_key(version) > version_key(minimums[key])):
                minimums[key] = version
            # Constraints only select versions for modules present through actual dependencies.
            if key not in appeared:
                return
        else:
            appeared.add(key)
        choices = [item for item in (version, minimums.get(key), selected.get(key)) if item]
        if not choices:
            return  # A versionless dependency may receive a constraint later in the traversal.
        version = max(choices, key=version_key)
        check_strict(key, version)
        pending.append((group, artifact, version))

    dependency_metadata = metadata + '\n' + (ROOT / 'runtime/build.gradle.kts').read_text()
    for coordinate in re.findall(r'(?:implementation|compileOnly)\("([^"()]+:[^"()]+:[^"()]+)"\)', dependency_metadata):
        request(*coordinate.split(':'))
    for group, artifact in [
        ('androidx.compose.material3', 'material3'),
        ('androidx.compose.material', 'material-icons-extended'),
        ('androidx.compose.ui', 'ui'),
        ('androidx.compose.foundation', 'foundation'),
    ]:
        request(group, artifact)
    # KGP adds this default dependency at its own version. It is a normal request, so a
    # higher transitive stdlib is never silently downgraded to the compiler's version.
    request('org.jetbrains.kotlin', 'kotlin-stdlib', kotlin_version)
    request('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', kotlin_version)
    request('org.jetbrains.kotlin', 'kotlin-compose-compiler-plugin-embeddable', kotlin_version)

    while pending:
        group, artifact, version = pending.pop(0)
        key = (group, artifact)
        version = max((version, minimums.get(key, version)), key=version_key)
        check_strict(key, version)
        if key in selected and version_key(selected[key]) >= version_key(version):
            continue
        selected[key] = version
        coordinate_path = CACHE / group.replace('.', '/') / artifact / version / f'{artifact}-{version}'
        cached_module = coordinate_path.with_name(coordinate_path.name + '.module')
        if cached_module.is_file():
            module = fetch(group, artifact, version, '.module')
        else:
            # Maven publications advertise Gradle metadata in their POM. A cached POM-only
            # compiler artifact must not repeatedly probe an unpublished optional .module.
            publication_pom = fetch(group, artifact, version, '.pom')
            module = (fetch(group, artifact, version, '.module')
                      if 'published-with-gradle-metadata' in publication_pom.read_text() else None)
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
                build_type = attrs.get('com.android.build.api.attributes.BuildTypeAttr')
                if build_type not in (None, 'release'):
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
                    request(target['group'], target['module'], target['version'])
                    results[key] = []
                    continue
        if node is not None:
            for dep in node.get('dependencyConstraints', []):
                request(dep['group'], dep['module'], dep.get('version'), constraint=True)
            for dep in node.get('dependencies', []):
                request(dep['group'], dep['module'], dep.get('version'))
            files = []
            for item in node.get('files', []):
                filename = item['url']
                if not filename.endswith(('.jar', '.aar')):
                    continue
                suffix = filename.removeprefix(f'{artifact}-{version}')
                files.append((group, artifact, version, suffix, item.get('sha256')))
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
            request(text(dep, 'groupId'), text(dep, 'artifactId'), text(dep, 'version'))
        packaging = text(pom, 'packaging', 'jar')
        # OSGi's bundle packaging publishes a normal JVM jar in Maven repositories.
        extension = 'jar' if packaging == 'bundle' else packaging
        results[key] = [] if packaging == 'pom' else [(group, artifact, version, '.' + extension, None)]

    unresolved = appeared - selected.keys()
    if unresolved:
        raise RuntimeError(f'Maven dependencies have no version or active constraint: {sorted(unresolved)}')
    # Resolve all version constraints before downloading binaries. Superseded intermediate
    # versions need metadata only and must not pollute the final classpath or its lock.
    files = set()
    for artifacts in results.values():
        for group, artifact, version, suffix, expected in artifacts:
            path = fetch(group, artifact, version, suffix)
            if expected and digest(path) != expected:
                raise RuntimeError(f'Maven metadata SHA-256 mismatch: {path.name}')
            files.add(path)
    files = sorted(files)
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
    from android_dependency_metadata import check as check_android_metadata
    requirements = check_android_metadata(ROOT, files)
    (options.report_dir / 'android-requirements.json').write_text(json.dumps(requirements, indent=2) + '\n')
    print(f'PASS actual AAR manifest/metadata requirements: {requirements["aar_count"]} libraries')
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
        content_target_verified = False
        if returncode == 0:
            from check_home_bar_content import check as check_content_target
            try:
                (options.report_dir / 'content-target.txt').write_text(check_content_target(output))
                content_target_verified = True
            except (AssertionError, subprocess.CalledProcessError) as failure:
                (options.report_dir / 'content-target-error.txt').write_text(str(failure) + '\n')
                returncode = 1
        receipt = {'returncode': returncode, 'kotlin_returncode': result.returncode,
                   'java_returncode': java_result.returncode if java_result else None,
                   'content_target_verified': content_target_verified,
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
