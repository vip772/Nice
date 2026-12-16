"""Direct c974f7cf/current production format-3 Codec round trips for the new switch.

No conversion or patched historical reader. Uses the existing generic Codec driver.
All generated fixtures and reports stay under /tmp/nice-xiaowei-ui-dev/.
"""
from pathlib import Path
import io
import json
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parents[1]
BASELINE = 'c974f7cf2416e5cc6fa1295e872c67b8ce8a7233'
FEATURE = 'quote_xiaowei.enabled'
WORK = Path('/tmp/nice-xiaowei-ui-dev')
DRIVER = ROOT / 'scripts/config_compat/TargetCodecTool.java'


def run(*command):
    subprocess.run(list(map(str, command)), cwd=ROOT, check=True)


def values(path):
    return dict(line.split('=', 1) for line in path.read_text('latin1').splitlines()
                if line and not line.startswith('#'))


def main():
    WORK.mkdir(parents=True, exist_ok=True)
    rows = []
    with tempfile.TemporaryDirectory(prefix='config-', dir=WORK) as temporary:
        work = Path(temporary)
        archive = subprocess.check_output(['git', 'archive', BASELINE, 'core/src/main/java'], cwd=ROOT)
        old_sources = []
        with tarfile.open(fileobj=io.BytesIO(archive)) as stream:
            for entry in stream.getmembers():
                if entry.isfile() and entry.name.endswith('.java'):
                    path = work / 'old-source' / entry.name
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_bytes(stream.extractfile(entry).read())
                    old_sources.append(path)
        classes = {}
        for name, sources in [('old', old_sources), ('current', sorted((ROOT / 'core/src/main/java').rglob('*.java')))]:
            output = work / (name + '-classes')
            output.mkdir()
            run('javac', '--release', '17', '-d', output, *sources, DRIVER)
            classes[name] = output

        def codec(version, action, backup, *paths):
            run('java', '-cp', classes[version], 'TargetCodecTool', action, str(backup).lower(), *paths)

        for version in classes:
            schema = work / (version + '-schema.tsv')
            codec(version, 'schema', False, schema)
            ids = {line.split('\t')[0] for line in schema.read_text().splitlines()}
            new_ids = {key for key in ids if key.startswith('quote_xiaowei.')}
            assert new_ids == ({FEATURE} if version == 'current' else set()), (version, new_ids)
            if version == 'current':
                assert FEATURE + '\tBoolean\tINCLUDE' in schema.read_text().splitlines()

        for backup in (False, True):
            for enabled in (False, True):
                case = work / f'{backup}-{enabled}'
                case.mkdir()
                old_props, old_binary, upgraded = [case / n for n in ('old.properties', 'old.bin', 'upgrade.properties')]
                old_props.write_text('diagnostics.logging_enabled=true\n')
                codec('old', 'write', backup, old_props, old_binary)
                codec('current', 'read', backup, old_binary, upgraded)
                assert values(upgraded)[FEATURE] == 'false', 'new feature must default off on upgrade'
                props, binary, before = [case / n for n in ('new.properties', 'new.bin', 'before.properties')]
                props.write_text(f'diagnostics.logging_enabled=true\n{FEATURE}={str(enabled).lower()}\n')
                codec('current', 'write', backup, props, binary)
                codec('current', 'read', backup, binary, before)
                assert values(before)[FEATURE] == str(enabled).lower()
                old_visible = case / 'old-visible.properties'
                codec('old', 'read', backup, binary, old_visible)
                assert FEATURE not in values(old_visible), 'old schema must not execute the unknown feature'
                assert values(old_visible)['diagnostics.logging_enabled'] == 'true'
                edited, after = case / 'edited.bin', case / 'after.properties'
                codec('old', 'edit', backup, binary, edited)
                codec('current', 'read', backup, edited, after)
                expected = values(before)
                expected['diagnostics.logging_enabled'] = 'false'
                assert values(after) == expected, 'old edit must preserve the new on/off field and all other values'
                for document in (old_binary, binary, edited):
                    assert int.from_bytes(document.read_bytes()[4:8], 'big') == 3, 'both actual writers must use format 3'
                rows.append({'enabled': enabled, 'backup': backup, 'old_to_new_default_off': 'PASS',
                             'old_known_projection': 'PASS', 'old_edit_then_reupgrade': 'PASS',
                             'all_supported_fields_equal': True})
                print(f'PASS quote config enabled={enabled} backup={backup}: real old/current format-3 upgrade/edit/reupgrade', flush=True)
    report = {'previous': BASELINE, 'current': 'worktree', 'formats': [3, 3], 'feature': FEATURE,
              'registered_quote_fields': [FEATURE], 'default': False, 'backup_policy': 'INCLUDE', 'cases': rows,
              'minimum_published_compatible_baseline': None,
              'boundary': 'Real unmodified historical/current core, Schema and Codec. No Android storage, ConfigStore, ZIP attachments, Binder, ART or coverage-install/device acceptance.'}
    (WORK / 'config-report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print('PASS 4/4 direct historical/current config/backup cases; quote media/prompt have no registered persisted keys')


if __name__ == '__main__':
    main()
