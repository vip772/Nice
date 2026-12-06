"""Actual published format-2 reader, compatible source candidate, and worktree codec round trips.
Historical direct reads must still reject; the explicit conversion path must round-trip.
"""
from pathlib import Path
import argparse
import json
import shutil
import subprocess
import tempfile
import zipfile
import config_compat as tool

ROOT = tool.ROOT


def properties(path):
    return dict(line.split('=', 1) for line in path.read_text('latin1').splitlines()
                if line and not line.startswith('#'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    report = {'format': 3, 'historical_target': tool.TARGET, 'current': 'worktree',
              'minimum_released_baseline': None,
              'candidate': 'f1cc2623 core + current Schema/Codec/ForwardSetting compatibility patch (unpublished)',
              'cases': [], 'negative_cases': []}
    with tempfile.TemporaryDirectory(prefix='nice-config-compat-check-') as temporary:
        work = Path(temporary)
        classes = tool.compile_tools(work)
        source = work / 'previous/core/src/main/java/com/nice/mm/core/config'
        for name in ['ConfigSchema.java', 'ConfigCodec.java', 'ForwardSetting.java']:
            shutil.copyfile(ROOT / 'core/src/main/java/com/nice/mm/core/config' / name, source / name)
        compatible = work / 'compatible-classes'
        compatible.mkdir()
        tool.run(['javac', '--release', '17', '-d', compatible,
                  *sorted((work / 'previous').rglob('*.java')), ROOT / 'scripts/config_compat/TargetCodecTool.java'])
        for backup in [False, True]:
            for enabled in [False, True]:
                case = work / ('case-%s-%s' % (backup, enabled))
                case.mkdir()
                settings = case / 'values.properties'
                settings.write_text('diagnostics.logging_enabled=true\ndisable_hot_update.enabled=%s\ninput_hint.template=\\u89c4\\u5219${totalMsg}\\n\\u540d\\u5355\nconversation_analysis.profile_1_key=synthetic-secret-only\n' % str(enabled).lower())
                new = case / 'new.bin'
                tool.java(classes['current'], 'write', backup, settings, new)
                # Real unpatched historical decoder must reject the new format.
                try:
                    tool.java(classes['target'], 'read', backup, new, case / 'unexpected.properties')
                except ValueError:
                    pass
                else:
                    raise AssertionError('Published old decoder unexpectedly accepted new format')
                # Old-to-new: old writer with its actual registry, not a handcrafted parser.
                old_settings = case / 'old.properties'
                old_settings.write_text('diagnostics.logging_enabled=true\n')
                old = case / 'old.bin'
                tool.java(classes['target'], 'write', backup, old_settings, old)
                old_props = case / 'upgraded.properties'
                tool.java(classes['current'], 'read', backup, old, old_props)
                assert properties(old_props)['disable_hot_update.enabled'] == 'false'
                # Patched candidate is an actual older feature registry plus protocol reader/writer.
                edited = case / 'candidate-edited.bin'
                tool.java(compatible, 'edit', backup, new, edited)
                after = case / 'candidate-upgraded.properties'
                tool.java(classes['current'], 'read', backup, edited, after)
                assert properties(after)['disable_hot_update.enabled'] == str(enabled).lower()
                assert properties(after)['diagnostics.logging_enabled'] == 'false'
                # Prepare -> genuine format-2 old reader -> old edit/save -> restore -> new reader.
                for archive in ([False, True] if backup else [False]):
                    folder = case / ('archive' if archive else 'binary')
                    folder.mkdir()
                    incoming = new
                    if archive:
                        incoming = folder / 'new.zip'
                        with zipfile.ZipFile(incoming, 'w') as stream:
                            stream.write(new, 'configuration.bin')
                            stream.writestr('media/' + 'a' * 64 + '.png', b'synthetic-attachment-byte-preservation')
                    converted = folder / 'old-document'
                    recovery = folder / 'recovery'
                    prepare = folder / 'prepare'; prepare.mkdir()
                    tool.transfer('prepare', incoming, converted, recovery, backup, prepare, classes)
                    assert (recovery / 'original').read_bytes() == incoming.read_bytes()
                    raw_old = folder / 'raw-old.bin'
                    tool.document(converted, raw_old)
                    edited_old = folder / 'edited-old.bin'
                    tool.java(classes['target'], 'edit', backup, raw_old, edited_old)
                    edited_doc = folder / 'edited-document'
                    tool.document(converted, folder / 'ignored.bin', edited_old, edited_doc)
                    restore = folder / 'restore'; restore.mkdir()
                    result = folder / 'new-result'
                    tool.transfer('restore', edited_doc, result, recovery, backup, restore, classes)
                    result_bin = folder / 'result.bin'
                    tool.document(result, result_bin)
                    result_props = folder / 'result.properties'
                    tool.java(classes['current'], 'read', backup, result_bin, result_props)
                    actual = properties(result_props)
                    original_props = folder / 'original.properties'
                    tool.java(classes['current'], 'read', backup, new, original_props)
                    expected = properties(original_props); expected['diagnostics.logging_enabled'] = 'false'
                    assert actual == expected
                    if archive:
                        with zipfile.ZipFile(result) as stream:
                            assert stream.read('media/' + 'a' * 64 + '.png') == b'synthetic-attachment-byte-preservation'
                    # Existing outputs and mode mismatches must fail without touching source/recovery.
                    before = result.read_bytes()
                    for label, selected_backup, destination in [
                            ('existing-output', backup, result), ('wrong-mode', not backup, folder / 'wrong-mode')]:
                        rejected = folder / ('reject-' + label); rejected.mkdir()
                        try:
                            tool.transfer('restore', edited_doc, destination, recovery, selected_backup, rejected, classes)
                        except (ValueError, OSError):
                            report['negative_cases'].append({'case': str(folder.relative_to(work)), 'rejected': label})
                        else:
                            raise AssertionError(label + ' not rejected')
                        assert result.read_bytes() == before
                        assert (recovery / 'original').read_bytes() == incoming.read_bytes()
                    report['cases'].append({'backup': backup, 'enabled': enabled, 'archive': archive,
                                            'historical_conversion_roundtrip': 'PASS', 'all_supported_fields_equal': True,
                                            'candidate_edit_roundtrip': 'PASS', 'unpatched_direct_read': 'EXPECTED_REJECTION'})
        bad = work / 'corrupt.bin'
        corrupt = bytearray((work / 'case-False-True/new.bin').read_bytes())
        corrupt[-1] ^= 1
        bad.write_bytes(corrupt)
        rejected = work / 'reject-corrupt'; rejected.mkdir()
        try:
            tool.transfer('prepare', bad, work / 'bad-output', work / 'bad-recovery', False, rejected, classes)
        except ValueError:
            assert not (work / 'bad-output').exists() and not (work / 'bad-recovery').exists()
            assert bad.read_bytes() == corrupt
            report['negative_cases'].append({'rejected': 'corrupt-input-preserved'})
        else:
            raise AssertionError('Corrupt input accepted')
        # Exercise the public CLI too, with a fresh compile and retained byte-identical originals.
        sample = work / 'case-False-True/new.bin'
        cli = work / 'cli-output'
        tool.run(['python3', ROOT / 'scripts/config_compat.py', 'prepare', '--input', sample,
                  '--output', cli, '--recovery', work / 'cli-recovery'])
        tool.java(classes['target'], 'read', False, cli, work / 'cli-verified.properties')
    report['result'] = 'PASS_LOCAL_ONLY'
    report['boundary'] = 'Real production core readers/writers and offline tool; archive media transport synthetic, not media validity or Android/SQLite/ART/device acceptance; patched candidate is not a released baseline'
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print('PASS 4 old-to-new and candidate roundtrips; 6 historical conversion roundtrips; 13 rejection/preservation checks; CLI; original data retained')


if __name__ == '__main__':
    main()
