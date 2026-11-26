"""Validate resolved Android library requirements before a source-only compiler check.

Reads the actual AAR manifests and aar-metadata.properties; Java/Kotlin compilation alone
cannot detect manifest minSdk conflicts or a library's minimum compile SDK/AGP requirements.
An override is accepted only when explicitly present in the application's manifest.
"""
from pathlib import Path
import re
import xml.etree.ElementTree as ET
import zipfile

ANDROID = '{http://schemas.android.com/apk/res/android}'
TOOLS = '{http://schemas.android.com/tools}'


def version_tuple(value):
    if not re.fullmatch(r'\d+(?:\.\d+){0,2}', value):
        raise ValueError(f'Unsupported Android build version: {value}')
    numbers = tuple(map(int, value.split('.')))
    return numbers + (0,) * (3 - len(numbers))


def check(root: Path, files: list[Path]) -> dict:
    app = (root / 'app/build.gradle.kts').read_text()
    build = (root / 'build.gradle.kts').read_text()
    min_sdk = int(re.search(r'\bminSdk\s*=\s*(\d+)', app).group(1))
    compile_sdk = int(re.search(r'\bcompileSdk\s*=\s*(\d+)', app).group(1))
    agp = re.search(r'id\("com.android.application"\) version "([^"]+)"', build).group(1)
    manifest = ET.parse(root / 'app/src/main/AndroidManifest.xml').getroot()
    uses = manifest.find('uses-sdk')
    overrides = set(filter(None, (part.strip() for part in
        (uses.get(TOOLS + 'overrideLibrary', '') if uses is not None else '').split(','))))
    # This check currently handles the app's integer base SDK DSL. Do not silently approve
    # minor/extension SDK requirements that the project's build script does not declare.
    constraints = []
    for path in files:
        if path.suffix != '.aar':
            continue
        with zipfile.ZipFile(path) as archive:
            node = ET.fromstring(archive.read('AndroidManifest.xml'))
            sdk = node.find('uses-sdk')
            library_min = int(sdk.get(ANDROID + 'minSdkVersion', '1')) if sdk is not None else 1
            package = node.get('package', '')
            properties = {}
            metadata = 'META-INF/com/android/build/gradle/aar-metadata.properties'
            if metadata in archive.namelist():
                for line in archive.read(metadata).decode().splitlines():
                    if '=' in line and not line.lstrip().startswith(('#', '!')):
                        key, value = line.split('=', 1)
                        properties[key.strip()] = value.strip()
            requirement = {
                'artifact': path.name, 'package': package, 'min_sdk': library_min,
                'min_compile_sdk': int(properties.get('minCompileSdk', '1')),
                'min_compile_sdk_minor': int(properties.get('minCompileSdkMinor', '0')),
                'min_compile_sdk_extension': int(properties.get('minCompileSdkExtension', '0')),
                'min_agp': properties.get('minAndroidGradlePluginVersion', '1.0.0'),
                'explicit_min_sdk_override': package in overrides,
            }
            constraints.append(requirement)
    failures = []
    for item in constraints:
        label = item['artifact']
        if item['min_sdk'] > min_sdk and not item['explicit_min_sdk_override']:
            failures.append(f'{label}: minSdk {item["min_sdk"]} exceeds app minSdk {min_sdk}')
        if item['min_compile_sdk'] > compile_sdk:
            failures.append(f'{label}: minCompileSdk {item["min_compile_sdk"]} exceeds {compile_sdk}')
        if item['min_compile_sdk_minor'] or item['min_compile_sdk_extension']:
            failures.append(f'{label}: minor/extension compile SDK requires explicit DSL review')
        if version_tuple(item['min_agp']) > version_tuple(agp):
            failures.append(f'{label}: minimum AGP {item["min_agp"]} exceeds {agp}')
    if failures:
        raise ValueError('Android dependency requirements failed:\n' + '\n'.join(failures))
    return {'min_sdk': min_sdk, 'compile_sdk': compile_sdk, 'agp': agp,
            'overrides': sorted(overrides), 'aar_count': len(constraints), 'libraries': constraints,
            'scope': 'Resolved AAR manifest/metadata requirements; no Gradle arbitration or ART proof'}
