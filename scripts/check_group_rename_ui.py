"""Current SDK-compiled rename helpers and layout source contracts; no device rendering."""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--classes-dir', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    compiled = args.classes_dir.resolve()
    manifest = json.loads((compiled/'validation.json').read_text())
    assert manifest['changed_inputs'] == []
    ui = ROOT/'app/src/main/java/com/nice/mm/ui'
    assert 'if (GroupRenameNavigation.owns(route))' in (ui/'FeaturesPage.kt').read_text()
    main = (ui/'GroupRenameMonitorPage.kt').read_text()
    assert main.count('.verticalScroll(') == 1 and 'LazyColumn' not in main
    assert 'selectRenameGroups(model.configuration' in main and 'model.paymentContactsVerified' in main
    assert 'PaymentChoiceRow' in main
    assert 'GradientEditor(saved, S.WXID_COLOR.defaultValue(), "微信 ID 链接颜色", colorStops = 1' in main, \
        'Rename link color must reuse the group-monitor spectrum picker with one color stop'
    assert 'OutlinedTextField(value, { if (it.length <= 9) value = it }' in main
    assert 'TextButton(onClick = { model.update(S.WXID_COLOR, value) }' in main
    settings = (ROOT/'core/src/main/java/com/nice/mm/core/feature/GroupRenameMonitorSettings.java').read_text()
    assert 'public static final SettingKey<String> WXID_COLOR' in settings and '"#576B95"' in settings
    assert 'TEXT, CARD_TITLE, CARD_DESC, WXID_COLOR, TEMPLATES, GROUP_RULES' in settings and 'BackupPolicy.INCLUDE' in settings

    management = (ui/'GroupRenameManagement.kt').read_text()
    assert management.count('LazyColumn(') == 3 and 'height(420.dp)' not in management
    assert 'Role.Checkbox' in management and '全选／取消当前筛选' in management
    assert 'deleteRenameGroups(model.configuration' in management and 'deleteRenameTemplate(model.configuration' in management
    assert 'bindRenameGroups(model.configuration' in management and '已绑定' in management
    editors = (ui/'GroupRenameEditors.kt').read_text()
    assert 'rememberSaveable(group)' in editors and 'rememberSaveable(id)' in editors
    assert 'TextFieldValue.Saver' in editors and 'insertRenameVariable(field, variable.token)' in editors
    assert editors.count('Modifier.weight(1f).fillMaxWidth().verticalScroll(') == 2
    assert 'model.updateAll(patch())' in editors
    deps = [compiled/'ui', compiled/'runtime', *map(Path,manifest['dependencies'])]
    cp = ':'.join(map(str,deps))
    compiler = ['java','-Xmx512m','-cp',':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17']
    with tempfile.TemporaryDirectory(prefix='nice-rename-ui-') as tmp:
        subprocess.run([*compiler,'-Werror','-Xfriend-paths='+str(compiled/'ui'),'-classpath',cp,'-d',tmp,
                        str(ROOT/'scripts/fixtures/group_rename_ui/GroupRenameEditsChecks.kt')],check=True,timeout=90)
        run = subprocess.run(['java','-cp',tmp+':'+cp,'com.nice.mm.ui.GroupRenameEditsChecks'],check=True,capture_output=True,text=True,timeout=45)
        print(run.stdout,end='')
    args.output.mkdir(parents=True,exist_ok=True)
    (args.output/'result.json').write_text(json.dumps({'status':'passed','result':run.stdout,
        'boundary':'Compiled production helper behavior and source guards; not Compose rendering, ART, Binder or device acceptance.'},ensure_ascii=False,indent=2)+'\n')
    print('PASS rename UI scroll/action ownership, Nice controls, stable drafts and live patches')
if __name__ == '__main__':
    main()
