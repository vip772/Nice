"""Validate retained full SDK compilation before reusing it for JVM behavior checks."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def load_sdk(directory):
    directory = Path(directory).resolve()
    metadata = json.loads((directory / 'validation.json').read_text())
    if (metadata['result'] != 'PASS' or metadata['changed_inputs']
            or metadata['compiler_result']['returncode'] != 0):
        raise ValueError('SDK compilation did not pass with stable inputs')
    snapshot = json.loads((Path(metadata['report_dir']) / 'inputs.json').read_text())
    current = {
        str(path.relative_to(ROOT))
        for module in ('core', 'runtime', 'script-engine', 'app')
        for suffix in ('*.java', '*.kt')
        for path in (ROOT / module / 'src/main/java').rglob(suffix)
    }
    if current != set(snapshot) or current != set(metadata['inputs']):
        raise ValueError('Production source membership changed since SDK compilation')
    changed = [name for name, digest in snapshot.items()
               if hashlib.sha256((ROOT / name).read_bytes()).hexdigest() != digest]
    if changed:
        raise ValueError('Production sources changed since SDK compilation: ' + ', '.join(changed))
    classes = Path(metadata['classes_dir'])
    dependencies = [Path(path) for path in metadata['dependencies']]
    if not (classes / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
        raise FileNotFoundError('Retained SDK output is incomplete')
    for path in dependencies:
        if not path.is_file():
            raise FileNotFoundError(path)
    print(f'PASS retained SDK input identity: {len(current)} current production files; '
          'reused compilation, not a fresh build', flush=True)
    return classes, dependencies
