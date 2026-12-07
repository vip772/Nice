"""Cross-revision real ConfigStore imports/edits/exports with the existing Android doubles."""
from pathlib import Path
import json
import subprocess
import tempfile
import zipfile
import config_compat as tool


def check_store_archives(current_classes, classpath, report=None, *, feature='disable_hot_update.enabled'):
    helper = tool.ROOT / 'scripts/config_compat/StoreArchiveTool.java'
    with tempfile.TemporaryDirectory(prefix='nice-store-compat-') as temporary:
        work = Path(temporary)
        tools = work / 'tools'
        tools.mkdir()
        classes = tool.compile_tools(tools)
        old_output = work / 'historical-classes'
        old_output.mkdir()
        runtime = work / 'historical-runtime'
        runtime.mkdir()
        names = ['ConfigStore', 'CustomAvatarMedia', 'HomeBarIconMedia', 'PaymentMediaStore',
                 'PaymentBackupArchive', 'MemberTitleConfigProtocol', 'GroupLeaveMonitorConfig',
                 'PaymentConfigProtocol', 'AnalysisConfigProtocol', 'SnsFakeConfigProtocol']
        sources = []
        for name in names:
            relative = 'runtime/src/main/java/com/nice/mm/runtime/config/' + name + '.java'
            path = runtime / (name + '.java')
            path.write_bytes(subprocess.check_output(['git', '-C', str(tool.ROOT), 'show', tool.TARGET + ':' + relative]))
            sources.append(path)
        tool.run(['javac', '--release', '17', '-cp', classpath, '-d', old_output,
                  *sorted((tools / 'previous').rglob('*.java')), *sources, helper])
        tool.run(['javac', '--release', '17', '-cp', classpath, '-d', current_classes, helper])
        rows = []
        for enabled in [False, True]:
            case = work / str(enabled)
            case.mkdir()
            incoming = case / 'new.zip'
            flag = str(enabled).lower()
            tool.run(['java', '-Dnice.compat.feature=' + feature, '-cp', classpath, 'StoreArchiveTool', 'create', case / 'source', incoming, flag])
            prepare = case / 'prepare'
            prepare.mkdir()
            old_document = case / 'old.zip'
            recovery = case / 'recovery'
            tool.transfer('prepare', incoming, old_document, recovery, True, prepare, classes)
            old_edited = case / 'old-edited.zip'
            tool.run(['java', '-Dnice.compat.feature=' + feature, '-cp', str(old_output) + ':' + classpath, 'StoreArchiveTool',
                      'edit', case / 'historical-install', old_document, old_edited])
            restore = case / 'restore'
            restore.mkdir()
            new_document = case / 'new-restored.zip'
            tool.transfer('restore', old_edited, new_document, recovery, True, restore, classes)
            exported = case / 'new-exported.zip'
            tool.run(['java', '-Dnice.compat.feature=' + feature, '-cp', classpath, 'StoreArchiveTool',
                      'verify', case / 'new-install', new_document, exported, flag])
            with zipfile.ZipFile(incoming) as source, zipfile.ZipFile(exported) as restored:
                original = {name: source.read(name) for name in source.namelist() if name.startswith('media/')}
                actual = {name: restored.read(name) for name in restored.namelist() if name.startswith('media/')}
                assert len(original) == 4 and actual == original
            rows.append({'new_feature_enabled': enabled, 'result': 'PASS', 'attachments': 4})
        result = {'historical_target': tool.TARGET, 'current': 'worktree', 'feature': feature, 'cases': rows,
                  'result': 'PASS_LOCAL_ONLY',
                  'boundary': 'Real historical/current ConfigStore, codecs, archive and media owners; explicit AtomicFile/SQLite/PNG/IPC doubles; not Android storage, real PNG codec, covering install or device acceptance'}
        if report is not None:
            Path(report).write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    print('PASS 2 actual historical/current ConfigStore import/edit/export/re-upgrade roundtrips; '
          'new feature on/off, old edits + Unicode preserved, 4 disabled icons byte-identical; '
          'explicit platform/SQLite/PNG doubles, not device acceptance')
