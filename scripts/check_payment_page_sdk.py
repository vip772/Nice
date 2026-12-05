"""Compile all production sources with the current project's resolved SDK/Compose dependencies.

Retains NICE_SDK_OUTPUT/runtime, the ui alias, and validation.json for regression callers;
the actual dependency resolution and single full compilation use check_home_bar_ui.py.
No Gradle, APK, production stubs, or previously compiled production classes are used.
"""
from contextlib import nullcontext
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from check_home_bar_ui import CACHE, ROOT


def main():
    destination = os.environ.get('NICE_SDK_OUTPUT')
    if destination:
        Path(destination).mkdir(parents=True, exist_ok=False)
    scope = nullcontext(destination) if destination else tempfile.TemporaryDirectory(prefix='nice-payment-page-')
    with scope as temporary:
        output = Path(temporary).resolve()
        classes = output / 'runtime'
        report = output / 'report'
        # Legacy UI checks use this path for Kotlin friend access; both names refer
        # to the same fresh compilation, without duplicated or reused classes.
        (output / 'ui').symlink_to('runtime', target_is_directory=True)
        result = subprocess.run([
            sys.executable, str(ROOT / 'scripts/check_home_bar_ui.py'),
            '--classes-dir', str(classes), '--report-dir', str(report),
        ])
        # Publish the compatibility receipt only after the real compiler has a receipt.
        # Dependency/SDK resolution failures keep their original nonzero exit status.
        if (report / 'result.json').is_file():
            receipt = json.loads((report / 'result.json').read_text())
            inputs = json.loads((report / 'inputs.json').read_text())
            lock = json.loads((report / 'dependencies.json').read_text())
            dependencies = []
            for entry in lock:
                artifact = CACHE / entry['path']
                if artifact.suffix == '.aar':
                    extracted = classes / (artifact.name + '.jar')
                    if extracted.is_file():
                        dependencies.append(str(extracted))
                elif artifact.suffix == '.jar':
                    dependencies.append(str(artifact))
            dependencies.extend([
                os.environ.get('NICE_ANDROID37_JAR', '/tmp/nice-android37-sdk/android.jar'),
                '/tmp/nice-stage2/api102.jar',
            ])
            passed = result.returncode == 0 and receipt['returncode'] == 0 and not receipt['changed_inputs']
            validation = {
                'result': 'PASS' if passed else 'FAIL',
                'inputs': sorted(inputs),
                'dependencies': dependencies,
                'changed_inputs': receipt['changed_inputs'],
                'classes_dir': str(classes),
                'report_dir': str(report),
                'compiler_result': receipt,
                'boundary': 'All production core/runtime/script-engine/app SDK/API102/Compose compilation only; no Gradle/APK/R8 or device acceptance',
            }
            (output / 'validation.json').write_text(json.dumps(validation, indent=2) + '\n')
        if result.returncode:
            raise SystemExit(result.returncode)
        print('PASS complete production SDK/API102/Compose check; compatibility receipt: ' + str(output / 'validation.json'))


if __name__ == '__main__':
    main()
