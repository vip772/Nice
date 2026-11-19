"""Prepare the existing direct compiler checks using Maven/Google artifacts; never invokes Gradle.

Artifacts stay outside the checkout. The SDK platform, official API102 AAR, compiler/plugin and
AndroidX dependencies are downloaded as data. No APK, signing or device operation is performed.
"""
from __future__ import annotations

import hashlib
import io
from pathlib import Path
import re
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path('/tmp/nice-local-checks')
CACHE = Path('/root/.gradle/caches')
KOTLIN = Path('/tmp/pl-kotlin-libs')
COMPOSE = Path('/tmp/nice-compose-deps')
NS = {'m': 'http://maven.apache.org/POM/4.0.0'}
CENTRAL = 'https://repo.maven.apache.org/maven2/'
GOOGLE = 'https://maven.aliyun.com/repository/google/'
POMS: dict[tuple[str, str, str], tuple[ET.Element, dict[str, str], dict[tuple[str, str], str]]] = {}
VISITED: set[tuple[str, str, str]] = set()
BOM: dict[tuple[str, str], str] = {}


def fetch(url: str) -> bytes:
    request = urllib.request.Request(url, headers={'User-Agent': 'Nice-Direct-Compiler-Checks/1'})
    with urllib.request.urlopen(request, timeout=90) as response:
        return response.read()


def artifact(group: str, name: str, version: str, suffix: str) -> bytes:
    relative = f'{group.replace(".", "/")}/{name}/{version}/{name}-{version}.{suffix}'
    target = ROOT / relative
    if target.is_file():
        return target.read_bytes()
    bases = (GOOGLE, CENTRAL) if group.startswith('androidx.') else (CENTRAL, GOOGLE)
    errors = []
    for base in bases:
        try:
            data = fetch(base + relative)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            return data
        except (urllib.error.URLError, TimeoutError) as error:
            errors.append(str(error))
    raise RuntimeError(f'Cannot download {group}:{name}:{version}.{suffix}: {errors}')


def expand(value: str, properties: dict[str, str]) -> str:
    for _ in range(12):
        next_value = re.sub(r'\$\{([^}]+)}', lambda match: properties.get(match[1], match[0]), value)
        if next_value == value:
            return value
        value = next_value
    return value


def pom(group: str, name: str, version: str):
    key = group, name, version
    if key in POMS:
        return POMS[key]
    xml = ET.fromstring(artifact(group, name, version, 'pom'))
    properties: dict[str, str] = {}
    managed: dict[tuple[str, str], str] = {}
    parent = xml.find('m:parent', NS)
    if parent is not None:
        pg, pa, pv = (parent.findtext('m:' + field, '', NS) for field in ('groupId', 'artifactId', 'version'))
        _, properties, managed = pom(pg, pa, pv)
        properties, managed = dict(properties), dict(managed)
    properties.update({'project.groupId': group, 'project.artifactId': name, 'project.version': version,
                       'pom.groupId': group, 'pom.artifactId': name, 'pom.version': version})
    own = xml.find('m:properties', NS)
    if own is not None:
        for item in own:
            properties[item.tag.split('}')[-1]] = item.text or ''
    for dependency in xml.findall('m:dependencyManagement/m:dependencies/m:dependency', NS):
        g = expand(dependency.findtext('m:groupId', '', NS), properties)
        a = expand(dependency.findtext('m:artifactId', '', NS), properties)
        v = expand(dependency.findtext('m:version', '', NS), properties)
        if dependency.findtext('m:scope', '', NS) == 'import':
            _, _, imported = pom(g, a, v)
            managed.update(imported)
        elif v:
            managed[g, a] = v
    POMS[key] = xml, properties, managed
    return POMS[key]


def install(group: str, name: str, version: str, compiler: bool = False):
    if group == 'org.jetbrains.kotlin' and name.startswith('kotlin-stdlib'):
        version = '2.4.0'
    elif group == 'androidx.lifecycle':
        version = '2.8.7'
    elif group == 'androidx.core' and name in ('core', 'core-ktx'):
        version = '1.16.0'
    elif group == 'androidx.annotation' and name in ('annotation', 'annotation-jvm'):
        version = '1.9.1'
    version = BOM.get((group, name), version)
    key = group, name, version
    if key in VISITED:
        return
    VISITED.add(key)
    xml, properties, managed = pom(*key)
    packaging = xml.findtext('m:packaging', 'jar', NS)
    if packaging != 'pom':
        kind = 'aar' if packaging == 'aar' else 'jar'
        data = artifact(group, name, version, kind)
        digest = hashlib.sha256(data).hexdigest()
        destination = CACHE / 'modules-2/files-2.1' / group / name / version / digest
        destination.mkdir(parents=True, exist_ok=True)
        (destination / f'{name}-{version}.{kind}').write_bytes(data)
        if kind == 'aar':
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                classes = archive.read('classes.jar') if 'classes.jar' in archive.namelist() else None
            if classes is not None:
                COMPOSE.mkdir(parents=True, exist_ok=True)
                (COMPOSE / f'{group}-{name}-{version}.aar').write_bytes(data)
                transformed = CACHE / '9.7.0/transforms' / f'nice-{name}-{version}' / 'transformed' / f'{name}-{version}' / 'jars'
                transformed.mkdir(parents=True, exist_ok=True)
                (transformed / 'classes.jar').write_bytes(classes)
            if group == 'io.github.libxposed' and classes is not None:
                target = Path('/tmp/nice-stage2/api102.jar')
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(classes)
        elif compiler or group in ('org.jetbrains.kotlin', 'org.jetbrains.intellij.deps') or name == 'annotations':
            KOTLIN.mkdir(parents=True, exist_ok=True)
            (KOTLIN / f'{name}-{version}.jar').write_bytes(data)
        if group == 'org.json':
            Path('/tmp/join-json-20240303.jar').write_bytes(data)
        print(f'{group}:{name}:{version} {len(data)} bytes', flush=True)
    for dependency in xml.findall('m:dependencies/m:dependency', NS):
        if dependency.findtext('m:scope', 'compile', NS) in ('test', 'provided', 'system'):
            continue
        if dependency.findtext('m:optional', '', NS) == 'true':
            continue
        g = expand(dependency.findtext('m:groupId', '', NS), properties)
        a = expand(dependency.findtext('m:artifactId', '', NS), properties)
        v = expand(dependency.findtext('m:version', '', NS), properties)
        v = BOM.get((g, a), v or managed.get((g, a), ''))
        if not v or '${' in v:
            raise RuntimeError(f'Unresolved dependency {g}:{a}:{v} from {key}')
        if v.startswith('['):
            v = v[1:].split(',')[0].rstrip(']')
        install(g, a, v, compiler=compiler)


def main():
    sdk = Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
    if not sdk.is_file():
        package = ROOT / 'platform-36_r02.zip'
        package.parent.mkdir(parents=True, exist_ok=True)
        if not package.is_file():
            package.write_bytes(fetch('https://dl.google.com/android/repository/platform-36_r02.zip'))
        with zipfile.ZipFile(package) as archive:
            entry = next(name for name in archive.namelist() if name.endswith('/android.jar'))
            sdk.parent.mkdir(parents=True, exist_ok=True)
            sdk.write_bytes(archive.read(entry))
        print(f'Android SDK 36 android.jar {sdk.stat().st_size} bytes', flush=True)
    _, _, versions = pom('androidx.compose', 'compose-bom', '2025.04.01')
    BOM.update(versions)
    for group, name, version in [
        ('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.0'),
        ('org.jetbrains.kotlin', 'kotlin-compose-compiler-plugin-embeddable', '2.4.0'),
        ('io.github.libxposed', 'api', '102.0.0'),
        ('com.linkedin.dexmaker', 'dexmaker', '2.28.3'),
        ('org.luckypray', 'dexkit', '2.0.1'),
        ('org.json', 'json', '20240303'),
        ('androidx.lifecycle', 'lifecycle-viewmodel-ktx', '2.8.7'),
        ('androidx.lifecycle', 'lifecycle-viewmodel-android', '2.8.7'),
        ('androidx.lifecycle', 'lifecycle-runtime-android', '2.8.7'),
        ('androidx.activity', 'activity-ktx', '1.10.1'),
        ('androidx.activity', 'activity-compose', '1.10.1'),
        ('androidx.compose.material3', 'material3', '1.3.2'),
        ('androidx.compose.material', 'material-icons-extended', '1.7.8'),
        ('androidx.compose.ui', 'ui', '1.8.0'),
        ('androidx.compose.foundation', 'foundation', '1.8.0'),
        ('androidx.core', 'core-ktx', '1.16.0'),
    ]:
        install(group, name, version, compiler=group == 'org.jetbrains.kotlin')
    # The embeddable compiler loads coroutines at runtime; include its resolved JVM runtime on that path.
    for jar in (CACHE / 'modules-2/files-2.1/org.jetbrains.kotlinx').glob('kotlinx-coroutines-core-jvm/*/*/*.jar'):
        (KOTLIN / jar.name).write_bytes(jar.read_bytes())
    print(f'PASS prepared {len(VISITED)} Maven coordinates; no Gradle/APK/device operation', flush=True)


if __name__ == '__main__':
    main()
