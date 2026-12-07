"""Real previous/current format-3 store and backup roundtrips for homepage style.

Invoked by check_payment_restore_runtime.py using its explicit Android doubles.
No production reader/writer is rewritten; historical core and store compile separately.
"""
from pathlib import Path
import io
import json
import subprocess
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PREVIOUS = '0742c8e673a9578ba7fb6e1edad7dd025484311f'

def check_home_list_style_archives(current_classes, classpath, report):
    helper = ROOT / 'scripts/config_compat/HomeListStyleStoreTool.java'
    names = ['ConfigStore', 'CustomAvatarMedia', 'HomeBarIconMedia', 'PaymentMediaStore',
             'PaymentBackupArchive', 'MemberTitleConfigProtocol', 'GroupLeaveMonitorConfig',
             'PaymentConfigProtocol', 'AnalysisConfigProtocol', 'SnsFakeConfigProtocol']
    with tempfile.TemporaryDirectory(prefix='nice-home-list-style-compat-') as temporary:
        work = Path(temporary)
        previous = work / 'previous'
        previous.mkdir()
        archive = subprocess.check_output(['git', '-C', str(ROOT), 'archive', PREVIOUS, 'core/src/main/java'])
        sources = []
        with tarfile.open(fileobj=io.BytesIO(archive)) as stream:
            for member in stream.getmembers():
                if member.isfile() and member.name.endswith('.java'):
                    path = work / 'source' / member.name
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_bytes(stream.extractfile(member).read())
                    sources.append(path)
        for name in names:
            path = work / 'source' / (name + '.java')
            relative = 'runtime/src/main/java/com/nice/mm/runtime/config/' + name + '.java'
            path.write_bytes(subprocess.check_output(['git', '-C', str(ROOT), 'show', PREVIOUS + ':' + relative]))
            sources.append(path)
        subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', str(previous),
                        *map(str, sources), str(helper)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', str(current_classes), str(helper)], check=True)

        def run(version, action, root, incoming, outgoing, mode, enabled, style):
            cp = str(previous) + ':' + classpath if version == 'previous' else classpath
            subprocess.run(['java', '-cp', cp, 'HomeListStyleStoreTool', action,
                            str(root), str(incoming), str(outgoing), mode, str(enabled).lower(), str(style)],
                           check=True, timeout=45)

        def attachments(document):
            with zipfile.ZipFile(document) as archive:
                return {n: archive.read(n) for n in archive.namelist() if n.startswith('media/')}

        rows = []
        for enabled in (False, True):
            old = work / ('old-' + str(enabled))
            old.mkdir()
            before = old / 'before.zip'
            run('previous', 'create-previous', old / 'install', before, before, 'local', enabled, 0)
            for mode in ('local', 'backup'):
                exported = old / (mode + '.zip')
                root = old / ('install' if mode == 'local' else 'import')
                run('current', 'verify-upgrade', root, before, exported, mode, enabled, 0)
                assert len(attachments(before)) == 4 and attachments(before) == attachments(exported)
                rows.append({'enabled': enabled, 'style': 'default capsule (0)',
                             'path': 'previous -> current ' + mode, 'result': 'PASS'})
            for style in (0, 1):
                case = work / (str(enabled) + '-' + str(style))
                case.mkdir()
                incoming, edited, exported = (case / n for n in ('new.zip', 'edited.zip', 'restored.zip'))
                local = case / 'same-install'
                run('current', 'create', local, incoming, incoming, 'local', enabled, style)
                for mode in ('local', 'backup'):
                    old_root = local if mode == 'local' else case / 'previous-import'
                    run('previous', 'edit-previous', old_root, incoming, edited, mode, enabled, style)
                    new_root = local if mode == 'local' else case / 'current-import'
                    run('current', 'verify', new_root, edited, exported, mode, enabled, style)
                    assert len(attachments(incoming)) == 4 and attachments(incoming) == attachments(exported)
                    rows.append({'enabled': enabled, 'style': style,
                                 'path': 'current -> previous edit -> current ' + mode, 'result': 'PASS'})
        result = {'result': 'PASS_LOCAL_ONLY', 'previous': PREVIOUS, 'current': 'worktree',
                  'formats': [3, 3], 'minimum_published_compatible_baseline': None,
                  'new_field': 'home_capsule_list.style', 'cases': rows, 'attachments_per_case': 4,
                  'rejection_checks': 'style -1/2 rejected without changing stored values',
                  'boundary': 'Unmodified historical/current core, ConfigStore, codec/archive/media code; explicit Android, SQLite, AtomicFile, PNG and IPC doubles. Not covering-install, ART or device acceptance.'}
        path = Path(report)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    print('PASS homepage list style: 12 actual previous/current store/backup paths, on/off x capsule/card, '
          'old edits + new field + Unicode + 4 disabled attachments preserved; platform doubles, not device acceptance')


def check_historical_style_conversion(report):
    """Fixed format-2 history requires explicit offline conversion, never direct downgrade."""
    import config_compat as tool

    def properties(path):
        return dict(line.split('=', 1) for line in path.read_text('latin1').splitlines()
                    if line and not line.startswith('#'))

    rows = []
    with tempfile.TemporaryDirectory(prefix='nice-home-style-format2-') as temporary:
        work = Path(temporary)
        classes = tool.compile_tools(work)
        for backup in (False, True):
            for enabled in (False, True):
                for style in (0, 1):
                    case = work / f'{backup}-{enabled}-{style}'
                    case.mkdir()
                    settings = case / 'settings.properties'
                    settings.write_text('diagnostics.logging_enabled=true\n'
                                        f'home_capsule_list.enabled={str(enabled).lower()}\n'
                                        f'home_capsule_list.style={style}\n'
                                        'home_capsule_list.shadow=4\nhome_capsule_list.glass=true\n')
                    new = case / 'current.bin'
                    tool.java(classes['current'], 'write', backup, settings, new)
                    try:
                        tool.java(classes['target'], 'read', backup, new, case / 'unsupported.properties')
                    except ValueError:
                        pass
                    else:
                        raise AssertionError('Unmodified format-2 reader accepted format 3')
                    expected_file = case / 'expected.properties'
                    tool.java(classes['current'], 'read', backup, new, expected_file)
                    expected = properties(expected_file)
                    expected['diagnostics.logging_enabled'] = 'false'
                    for archive in ((False, True) if backup else (False,)):
                        folder = case / str(archive)
                        folder.mkdir()
                        incoming = new
                        if archive:
                            incoming = folder / 'current.zip'
                            with zipfile.ZipFile(incoming, 'w') as stream:
                                stream.write(new, 'configuration.bin')
                        prepared = folder / 'prepared'
                        recovery = folder / 'recovery'
                        prepare_work = folder / 'prepare-work'
                        prepare_work.mkdir()
                        tool.transfer('prepare', incoming, prepared, recovery, backup, prepare_work, classes)
                        assert (recovery / 'original').read_bytes() == incoming.read_bytes()
                        old_raw, edited_raw = folder / 'old.bin', folder / 'edited.bin'
                        tool.document(prepared, old_raw)
                        tool.java(classes['target'], 'edit', backup, old_raw, edited_raw)
                        edited_document = folder / 'old-edited'
                        tool.document(prepared, folder / 'unused', edited_raw, edited_document)
                        restore_work = folder / 'restore-work'
                        restore_work.mkdir()
                        restored = folder / 'restored'
                        tool.transfer('restore', edited_document, restored, recovery, backup, restore_work, classes)
                        restored_raw, actual_file = folder / 'restored.bin', folder / 'actual.properties'
                        tool.document(restored, restored_raw)
                        tool.java(classes['current'], 'read', backup, restored_raw, actual_file)
                        assert properties(actual_file) == expected
                        rows.append({'enabled': enabled, 'style': style, 'backup': backup, 'zip': archive,
                                     'unmodified_direct_read': 'EXPECTED_REJECTION',
                                     'prepare_old_edit_restore': 'PASS', 'all_supported_fields_equal': True})
    Path(report).write_text(json.dumps({'result': 'PASS_LOCAL_ONLY', 'historical_target': tool.TARGET,
                                       'current': 'worktree', 'cases': rows,
                                       'minimum_published_compatible_baseline': None,
                                       'boundary': 'Real unmodified format-2/current codecs and existing offline prepare/restore. Not direct downgrade or device acceptance.'},
                                      ensure_ascii=False, indent=2) + '\n')
    print('PASS homepage style historical format-2: 12 explicit offline conversion paths; '
          'on/off x capsule/card retained; unmodified direct reads correctly rejected')


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--historical-report', type=Path, required=True)
    args = parser.parse_args()
    args.historical_report.parent.mkdir(parents=True, exist_ok=True)
    check_historical_style_conversion(args.historical_report)
