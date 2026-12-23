"""Current compiled monitor helpers and UI source contracts; no Android/ART layout acceptance."""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--classes-dir', type=Path, required=True, help='Persistent check_payment_page_sdk.py output directory')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    compiled = args.classes_dir.resolve()
    manifest = json.loads((compiled/'validation.json').read_text())
    assert manifest['changed_inputs'] == []
    ui = ROOT/'app/src/main/java/com/nice/mm/ui'
    screen = (ui/'GroupLeaveMonitorScreens.kt').read_text()
    # The two switch groups have labelled headings; templates retain section cards.
    sections = ['Text("系统消息", style = MaterialTheme.typography.labelLarge',
                'Text("进退群回复", style = MaterialTheme.typography.labelLarge',
                'MonitorSection("文本模板")', 'MonitorSection("卡片模板")']
    assert all(screen.count(marker) == 1 for marker in sections)
    positions = [screen.index(marker) for marker in sections]
    assert positions == sorted(positions)
    assert 'MonitorText(model, S.LEAVE_NOTICE_TEXT' in screen and 'MonitorText(model, S.INVITE_NOTICE_TEXT' in screen
    assert 'monitorLeaveVariables' in screen and 'monitorInviteVariables' in screen
    assert 'PaymentChoiceRow' in screen and 'MonitorDelay(model)' in screen
    assert 'group-leave-monitor/' in (ui/'FeaturesPage.kt').read_text()
    management = (ui/'GroupLeaveMonitorManagement.kt').read_text()
    assert management.count('LazyColumn(Modifier.weight(1f)') == 3
    assert 'remember(templates, bindings)' in management and 'matchesSearch(query.trim())' in management
    assert 'mutableStateOf(ArrayList(groups))' in management and 'rememberSaveable(rawTemplates)' in management
    assert 'MonitorBottomActions' in management and 'Role.Checkbox' in management
    editors = (ui/'GroupLeaveMonitorEditors.kt').read_text()
    assert 'monitorSaveReplyDraft' in editors and 'model.update(' not in editors
    assert 'rememberSaveable(groupId)' in editors and 'rememberSaveable(templateId)' in editors
    for action in ['随机填充文本', '恢复全局文本', '随机填充卡片', '恢复全局卡片', '删除当前群']:
        assert action in editors
    picker = (ui/'GroupLeaveMonitorPickers.kt').read_text()
    assert 'NiceDialogSurface(Modifier.fillMaxSize())' in picker and 'LazyColumn(Modifier.weight(1f)' in picker
    assert 'NiceDialogButton(onClick = dismiss, secondary = true' in picker and 'if (save(result)) dismiss()' in picker
    for page, count in ((management, 1), (editors, 2)):
        assert page.count('NiceAlertDialog(purpose = DialogPurpose.Destructive') == count
        assert page.count('NiceDialogButton(danger = true,') == count
        assert page.count('NiceDialogButton(secondary = true,') == count
    current = '\n'.join(p.read_text() for p in ui.glob('GroupLeaveMonitor*.kt'))
    for retired in ['GroupLeaveFavoritesProtocol', 'importGroupLeaveMedia', 'monitorMediaKeys', 'monitorDelayKeys', 'MonitorFavorite', 'mediaSequence', 'DelayMs']:
        assert retired not in current, retired
    assert 'if (colors.size == 1) colors + colors else colors' in (ui/'GradientEditor.kt').read_text()
    deps = [Path('/tmp/join-json-20240303.jar'), compiled/'ui', compiled/'runtime', *map(Path, manifest['dependencies'])]
    cp = ':'.join(map(str, deps))
    compiler = ['java', '-Xmx512m', '-cp', ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    with tempfile.TemporaryDirectory(prefix='nice-group-ui-current-') as tmp:
        subprocess.run([*compiler, '-Werror', '-Xfriend-paths='+str(compiled/'ui'), '-classpath', cp, '-d', tmp,
                        str(ROOT/'scripts/fixtures/group_leave_monitor_ui/GroupLeaveMonitorEditsChecks.kt')], check=True, timeout=90)
        run = subprocess.run(['java', '-cp', tmp+':'+cp, 'com.nice.mm.ui.GroupLeaveMonitorEditsChecks'],
                             check=True, capture_output=True, text=True, timeout=45)
        print(run.stdout, end='')
    args.output.mkdir(parents=True, exist_ok=True)
    (args.output/'result.json').write_text(json.dumps({'status':'passed', 'compiled':str(compiled), 'result':run.stdout,
        'boundary':'Production compiled helper behavior and UI source guards only; no Compose rendering or Android/ART acceptance.'}, ensure_ascii=False, indent=2)+'\n')
    print('PASS section ordering/conditional editors, single scroll ownership, fixed management actions, Nice choice/theme and retired UI guards')

if __name__ == '__main__':
    main()
