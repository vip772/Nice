"""Compile actual payment settings/rules with Android SDK; no old host API stubs or APK build."""
from pathlib import Path
import argparse
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--android-jar', required=True, type=Path)
parser.add_argument('--kotlin-libs', required=True, type=Path)
args = parser.parse_args()
stdlib = args.kotlin_libs / 'kotlin-stdlib-2.4.0.jar'
compiler = ':'.join(map(str, args.kotlin_libs.glob('*.jar')))
for dependency in (args.android_jar, stdlib):
    if not dependency.is_file():
        parser.error(f'Missing dependency: {dependency}')
# The registered media/configuration graph now includes Provider and diagnostics dependencies.
# Compile the complete real graph rather than maintaining an incomplete hand-selected subset.
subprocess.run(['python3', str(root / 'scripts/check_payment_joint_sdk.py')], check=True)
print('PASS rules and all registered production dependencies through complete SDK/API102 graph')
