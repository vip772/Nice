"""Direct format-3 previous/current real ConfigStore round trips (platform storage doubles)."""
from pathlib import Path
import io
import json
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parents[1]
BASELINE = '28f5a6cd20451b54cc1e5d90671c905c92b6ed7c'
FEATURE = 'new_group_mute.enabled'


def check_direct_store_archives(current_classes, classpath, report=None, *, baseline=BASELINE, feature=FEATURE, integer_feature=None, integer_value=4, parent_feature=None, check_upgrade=False, retained_key=False, integer_default=2, string_feature=None, string_value="", string_default=""):
    helper = ROOT / 'scripts/config_compat/StoreArchiveTool.java'
    names = ['ConfigStore', 'CustomAvatarMedia', 'HomeBarIconMedia', 'PaymentMediaStore',
             'PaymentBackupArchive', 'MemberTitleConfigProtocol', 'GroupLeaveMonitorConfig',
             'PaymentConfigProtocol', 'AnalysisConfigProtocol', 'SnsFakeConfigProtocol']
    with tempfile.TemporaryDirectory(prefix='nice-new-group-store-') as temporary:
        work = Path(temporary)
        previous = work / 'previous'
        previous.mkdir()
        archive = subprocess.check_output(['git', '-C', str(ROOT), 'archive', baseline, 'core/src/main/java'])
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
            path.write_bytes(subprocess.check_output(['git', '-C', str(ROOT), 'show', baseline + ':' + relative]))
            sources.append(path)
        subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', str(previous),
                        *map(str, sources), str(helper)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', classpath, '-d', str(current_classes), str(helper)], check=True)
        def run(version, *arguments):
            cp = str(previous) + ':' + classpath if version == 'previous' else classpath
            properties = ['-Dnice.compat.feature=' + feature]
            if retained_key:
                properties += ['-Dnice.compat.retained_key=true']
            if integer_feature:
                properties += ['-Dnice.compat.integer=' + integer_feature, '-Dnice.compat.integer.value=' + str(integer_value),
                               '-Dnice.compat.integer.default=' + str(integer_default)]
            if string_feature:
                properties += ['-Dnice.compat.text=' + string_feature, '-Dnice.compat.text.value=' + string_value,
                               '-Dnice.compat.text.default=' + string_default]
            if parent_feature:
                properties += ['-Dnice.compat.parent=' + parent_feature]
            subprocess.run(['java', *properties, '-cp', cp,
                            'StoreArchiveTool', *map(str, arguments)], check=True, timeout=45)
        rows = []
        for enabled in [False, True]:
            case = work / str(enabled)
            case.mkdir()
            incoming, edited, exported = (case / n for n in ['new.zip', 'edited.zip', 'restored.zip'])
            local = case / 'same-install'
            flag = str(enabled).lower()
            if parent_feature or check_upgrade:
                old_local = case / 'old-install'
                old_archive = case / 'old.zip'
                run('previous', 'create-previous', old_local, old_archive, flag)
                run('current', 'verify-upgrade-local', old_local, old_archive, exported, flag)
                rows.append({'enabled': enabled, 'path': 'previous storage -> current' if retained_key else 'previous storage -> current defaults', 'result': 'PASS'})
                run('current', 'verify-upgrade', case / 'upgraded-backup', old_archive, exported, flag)
                rows.append({'enabled': enabled, 'path': 'previous backup -> current' if retained_key else 'previous backup -> current defaults', 'result': 'PASS'})
            run('current', 'create', local, incoming, flag)
            # No restore/clearing between these commands: read the same retained AtomicFile.
            run('previous', 'edit-local', local, incoming, edited)
            run('current', 'verify-local', local, edited, exported, flag)
            rows.append({'enabled': enabled, 'path': 'retained storage -> previous edit -> current', 'result': 'PASS'})
            run('previous', 'edit', case / 'old-backup', incoming, edited)
            run('current', 'verify', case / 'new-backup', edited, exported, flag)
            rows.append({'enabled': enabled, 'path': 'backup -> previous import/edit/export -> current import', 'result': 'PASS'})
        result = {'previous': baseline, 'current': 'worktree', 'feature': feature, 'parent_feature': parent_feature,
                  'integer_feature': integer_feature, 'integer_value': integer_value if integer_feature else None, 'formats': [3, 3],
                  'minimum_published_compatible_baseline': None, 'string_feature': string_feature, 'cases': rows,
                  'attachments_per_case': 4,
                  'boundary': 'Real historical/current core, store/archive/media; Android/SQLite/AtomicFile/PNG/IPC doubles. Not coverage-install or device acceptance.'}
        if report:
            path = Path(report)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
        print('PASS direct previous/current retained storage and backup: ' + str(len(rows)) + ' cases, 4 attachments each; no conversion required')