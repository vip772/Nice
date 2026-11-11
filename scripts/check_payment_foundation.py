"""Payment foundation regressions only; does not validate the unfinished feature or build an APK."""
from pathlib import Path
import argparse
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--android-jar', type=Path)
args = parser.parse_args()
with tempfile.TemporaryDirectory(prefix='nice-payment-') as output:
    sources = list((root / 'core/src').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', output,
                    *map(str, sources)], check=True)
    for suite in ('CoreChecks', 'FrameworkChecks', 'UiFoundationChecks', 'ControlChecks',
                  'SharedChecks', 'FeatureSelectionChecks', 'FeatureContextChecks',
                  'MentionChecks', 'AntiRecallChecks', 'HostFoundationChecks',
                  'KeyedCallbackChecks', 'PaymentSettingChecks', 'PaymentTransactionChecks', 'PaymentStatisticsChecks', 'BoundedStateChecks', 'PaymentHookChecks', 'RecentEventChecks', 'PaymentNoticeChecks', 'PaymentStatRecoveryChecks'):
        subprocess.run(['java', '-cp', output, 'com.nice.mm.core.' + suite], check=True)
    if args.android_jar is not None:
        if not args.android_jar.is_file():
            parser.error('Android SDK jar does not exist')
        # Full production SDK dependencies are maintained by the joint compiler.
        subprocess.run(['python3', str(root / 'scripts/check_payment_joint_sdk.py')], check=True)
        print('PASS: payment foundation plus full real SDK/API102 joint compilation')
print('Payment foundation checks complete; feature integration, UI, full runtime and device acceptance remain pending.')
