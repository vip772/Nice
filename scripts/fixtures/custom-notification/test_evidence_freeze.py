"""Local evidence-guard regressions; no SDK/production compilation or notification behavior claim."""
import contextlib
import importlib.util
import io
import json
import re
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[3]
SPEC = importlib.util.spec_from_file_location('notification_evidence_checker', ROOT / 'scripts/check_custom_notification.py')
CHECKER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CHECKER)


class EvidenceChecks(unittest.TestCase):
    def test_class_byte_change_addition_and_removal_are_visible(self):
        with tempfile.TemporaryDirectory(prefix='nice-notification-evidence-') as tmp:
            sdk = Path(tmp)
            one = sdk / 'Real.class'
            one.write_bytes(b'original')
            before = CHECKER.sdk_classes(sdk)
            one.write_bytes(b'replaced')  # Same length; timestamps and byte count cannot hide replacement.
            self.assertEqual(CHECKER.changed_inputs(before, CHECKER.sdk_classes(sdk)), ['Real.class'])
            two = sdk / 'Added.class'
            two.write_bytes(b'new')
            self.assertEqual(CHECKER.changed_inputs(before, CHECKER.sdk_classes(sdk)), ['Added.class', 'Real.class'])
            self.assertEqual(CHECKER.changed_inputs({'removed.class': 'old'}, CHECKER.sdk_classes(sdk)),
                             ['Added.class', 'Real.class', 'removed.class'])

    def test_every_actual_transitive_fixture_producer_and_inventory_is_frozen(self):
        paths = set(CHECKER.validation_inputs())
        for name in ('check_payment_database_runtime.py', 'check_payment_message_payload.py',
                     'check_payment_favorite_runtime.py', 'check_payment_video_runtime.py',
                     'check_transfer_accounts.py', 'check_logging.py', 'avatar_runtime_fixtures.py',
                     'bubble_image_fixtures.py', 'payment_transfer_installation_fixtures.py'):
            self.assertIn(ROOT / 'scripts' / name, paths)
        self.assertIn(ROOT / 'docs/evidence/auto-redpacket/step03-hook-inventory-3180.json', paths)
        for subtree in ('message-platform', 'custom-notification'):
            for path in (ROOT / 'scripts/fixtures' / subtree).rglob('*.java'):
                self.assertIn(path, paths)
        checker_text = (ROOT / 'scripts/check_custom_notification.py').read_text()
        choices = re.search(r"choices=SUITES", checker_text)
        self.assertIsNotNone(choices)
        registered = {match for match in re.findall(r'suites\.put\("([a-z0-9-]+)"',
                      (ROOT / 'scripts/fixtures/custom-notification/CustomNotificationChecks.java').read_text())}
        self.assertEqual(registered, set(CHECKER.SUITES))

    def test_json_dependency_byte_replacement_is_visible(self):
        with tempfile.TemporaryDirectory(prefix='nice-notification-json-') as tmp:
            jar = Path(tmp) / 'runtime-json.jar'
            jar.write_bytes(b'jar-one')
            before = CHECKER.hashes([jar])
            jar.write_bytes(b'jar-two')
            self.assertEqual(CHECKER.changed_inputs(before, CHECKER.hashes([jar])), [str(jar)])

    def test_stale_sdk_refusal_keeps_failure_receipt_and_replaces_older_latest_pass(self):
        with tempfile.TemporaryDirectory(prefix='nice-notification-refusal-') as tmp:
            work = Path(tmp) / 'work'
            work.mkdir()
            (work / 'latest-result.json').write_text('{"status":"PASS","old":true}')
            sdk = Path(tmp) / 'sdk'
            sdk.mkdir()
            inputs = Path(tmp) / 'inputs.json'
            inputs.write_text('{}')
            command = ['check_custom_notification.py', '--sdk', str(sdk), '--sdk-inputs', str(inputs), '--work', str(work)]
            # Refusal must occur before javac/java or native fixture imports. No installer is replaced.
            with patch.object(sys, 'argv', command), patch.object(CHECKER.subprocess, 'run', side_effect=AssertionError('compiler must not run')) as compiler:
                with contextlib.redirect_stdout(io.StringIO()), self.assertRaisesRegex(AssertionError, 'SDK source drift'):
                    CHECKER.main()
            compiler.assert_not_called()
            run, = work.glob('run-*')
            result = json.loads((run / 'result.json').read_text())
            self.assertEqual(result['status'], 'FAIL')
            self.assertEqual(result['commands'], [])
            self.assertEqual(result['failure']['type'], 'AssertionError')
            self.assertTrue((run / 'sdk-mismatch.json').is_file())
            self.assertTrue((run / 'inputs-before.json').is_file())
            self.assertTrue((run / 'inputs-after.json').is_file())
            self.assertEqual(json.loads((work / 'latest-result.json').read_text())['status'], 'FAIL')


if __name__ == '__main__':
    unittest.main(verbosity=2)
