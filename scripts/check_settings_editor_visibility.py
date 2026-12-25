"""Source contracts for independent activation and hidden settings editors.
Real compilation/runtime checks are separate; this is not Compose rendering acceptance.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / 'app/src/main/java/com/nice/mm/ui'


def block(source, marker):
    """Read one balanced Kotlin block, ignoring strings/comments in brace counting."""
    start = source.index('{', source.index(marker))
    tokens = re.finditer(r'"(?:\\.|[^"\\])*"|//[^\n]*|/\*[\s\S]*?\*/|[{}]', source[start:])
    depth = 0
    for token in tokens:
        if token.group() == '{':
            depth += 1
        elif token.group() == '}':
            depth -= 1
            if depth == 0:
                return source[start + 1:start + token.start()]
    raise AssertionError('Unclosed Kotlin block: ' + marker)


def check():
    time = block((UI / 'ChatTimeStylePage.kt').read_text(), 'internal fun ChatTimeStylePage(')
    assert 'val enabled = model.value(S.ENABLED)' in time
    assert 'val editingFormat = formatPage && enabled' in time
    switch = block(time, 'if (!editingFormat)')
    assert 'FeatureSwitchCard(S.TITLE, enabled, !model.busy)' in switch
    assert 'model.update(S.ENABLED, it)' in switch
    assert time.count('S.ENABLED') == 2 and 'model.updateAll' not in time
    stop = time.index('if (!enabled) return@Column')
    assert time.index('FeatureSwitchCard(') < stop
    for editor in ('PaymentChoiceRow(', 'OutlinedTextField(', 'OutlinedCard(', 'Text("调整聊天记录'):
        assert stop < time.index(editor), editor
    mode = block(time, 'PaymentChoiceRow(')
    assert 'model.update(S.MODE, choices[index])' in mode and 'S.ENABLED' not in mode
    assert 'model.update(S.FORMAT, it.take(256), deferred = true)' in time

    source = (UI / 'GroupRenameMonitorPage.kt').read_text()
    main = block(source, 'private fun GroupRenameMain(')
    notice = block(main, 'if (model.value(S.NOTICE_ENABLE))')
    send = block(main, 'if (model.value(S.SEND_ENABLE))')
    notice_editors = ('GroupRenameSettingText(model, S.NOTICE_TEXT', 'GroupRenameChoice("系统消息适用群"',
                      'RenameEntry("选择系统消息适用群"', 'GroupRenameSettingColor(model)')
    send_editors = ('RenameEntry("选择监听群"', 'RenameEntry("监听群独立配置"', 'RenameEntry("改名模板"',
                    'RenameEntry("批量套用模板"', 'RenameDelay(', 'GroupRenameChoice("提醒类型"',
                    'GroupRenameChoice("发送顺序"', 'GroupRenameSettingText(model, S.TEXT',
                    'GroupRenameSettingText(model, S.CARD_TITLE', 'GroupRenameSettingText(model, S.CARD_DESC')
    for editors, visible in ((notice_editors, notice), (send_editors, send)):
        for editor in editors:
            assert main.count(editor) == 1 and visible.count(editor) == 1, editor
    assert 'PaymentSwitchRow' not in notice + send
    assert main.count('FeatureSwitchCard(') == 2
    for key in ('NOTICE_ENABLE', 'SEND_ENABLE'):
        assert f'model.update(S.{key}, it)' in main
    assert 'S.SEND_ENABLE' not in notice and 'S.NOTICE_ENABLE' not in send

    page = block(source, 'internal fun GroupRenameMonitorPage(')
    assert 'val editorEnabled = if (route == GroupRenameNavigation.NOTICE_GROUPS)' in page
    assert 'val pageRoute = if (editorEnabled) route else S.ROUTE' in page
    gate = page.index('val pageRoute =')
    assert 'model.value(S.NOTICE_ENABLE)' in page[:gate] and 'model.value(S.SEND_ENABLE)' in page[:gate]
    assert gate < page.index('GroupRenameNavigation.picker(pageRoute)')
    for call in ('GroupRenamePicker(model, pageRoute', 'groupId(pageRoute)', 'templateId(pageRoute)'):
        assert call in page, call
    for route in ('GROUPS', 'TEMPLATES', 'BATCH'):
        assert f'pageRoute == GroupRenameNavigation.{route}' in page
    assert 'model.update' not in page, 'Hiding a disabled editor must not rewrite saved data'
    print('PASS independent time switch; mode-only writes; disabled root/format editors hidden; '
          'rename notice/send editor scopes and disabled child-route fallback (source contracts, not rendering)')


def check_mention_recall():
    for filename, prefix, children in (
            ('MentionExtensionPage.kt', 'Mention', ('ALL', 'HIDDEN', 'EMOJI', 'HIGHLIGHT', 'NOTICE', 'AVATAR')),
            ('AntiRecallPage.kt', 'Recall', ('KEEP_SELF', 'NOTICE_MARKER', 'DYNAMIC', 'NOTICE'))):
        source = (UI / filename).read_text()
        page = block(source, 'internal fun ' + filename[:-3] + '(')
        guard = ''
        if prefix == 'Mention':
            marker = 'if (!model.value(Settings.ENABLED)) {'
            guard = block(page, marker)
            assert 'return@Column' in guard and 'model.message' in guard
            gate = page.index(marker)
            child = 'if (model.value(Settings.HIDDEN)) {'
            assert gate < page.index(child)
            picker = block(page, child)
            assert 'MonitorSwitchRow(TextMentionSettings.TITLE' in picker
            assert 'model.update(TextMentionSettings.CARRIER, if (it) specified else 0)' in picker
            assert 'TextMentionSettings.ENABLED' not in page
        else:
            gate = page.index('if (!model.value(Settings.ENABLED)) return@Column')
        if prefix == 'Mention':
            assert page.index('FeatureSwitchCard(') < gate
            assert 'model.update(Settings.ENABLED, it)' in page[:gate]
        else:
            assert page.index('FeatureSwitchCard(') < gate
            assert 'model.update(Settings.ENABLED, it)' in page[:gate]
        for child in children:
            assert page.count(prefix + 'Switch(model, Settings.' + child + ',') == 1
            assert gate < page.index(prefix + 'Switch(model, Settings.' + child + ',')
            assert prefix + 'Switch(model, Settings.' + child + ',' not in guard
        assert 'model.updateAll' not in source and 'defaultValue()' not in source
        switch = block(source, 'private fun ' + prefix + 'Switch(')
        assert 'MonitorSwitchRow(title, model.value(key), !model.busy)' in switch
        assert switch.count('model.update(key, it)') == 1
    source = (UI / 'MentionExtensionPage.kt').read_text()
    page = block(source, 'internal fun MentionExtensionPage(')
    for key, editors in (('ALL', ('MentionInput(model, Settings.COMMAND,',)),
                         ('HIGHLIGHT', ('GradientEditor(model, Settings.HIGHLIGHT_COLOR,',)),
                         ('NOTICE', ('GradientEditor(model, Settings.NOTICE_COLOR,',)),
                         ('AVATAR', ('PaymentChoiceRow(', 'GradientEditor(model, Settings.AVATAR_COLOR,'))):
        visible = block(page, 'if (model.value(Settings.' + key + '))')
        for editor in editors:
            assert page.count(editor) == visible.count(editor) == 1, (key, editor)
        assert 'Settings.ENABLED' not in visible
    command = block(source, 'private fun MentionInput(')
    assert 'remember(saved)' in command and 'key.accepts(text)' in command
    assert 'model.update(key, text)' in command and 'TextButton(' in command
    assert 'enabled = valid && text != saved && !model.busy' in command
    assert 'isError = !valid, enabled = !model.busy' in command
    assert 'colorStops = 2, compact = true' in block(page, 'if (model.value(Settings.HIGHLIGHT))')
    assert page.count('compact = true') == 3
    source = (UI / 'AntiRecallPage.kt').read_text()
    page = block(source, 'internal fun AntiRecallPage(')
    motion = block(page, 'if (model.value(Settings.DYNAMIC))')
    for key in ('STYLE', 'COLORS', 'PERIOD', 'WIDTH'):
        name = 'Settings.' + key
        assert name in motion and page.count(name) == motion.count(name)
    assert 'PaymentChoiceRow(' in motion and 'colorStops = 3, compact = true' in motion
    assert 'Settings.NOTICE_MARKER' not in motion and 'Settings.NOTICE)' not in motion
    notice = block(page, 'if (model.value(Settings.NOTICE))')
    assert page.count('RecallInput(') == notice.count('RecallInput(') == 1
    assert 'RecallInput(model, Settings.NOTICE_TEXT, "提示文字", 200)' in notice
    editor = block(source, 'private fun RecallInput(')
    for contract in ('TextFieldValue(saved, TextRange(saved.length))', 'LaunchedEffect(saved)',
                     'DisposableEffect(model) { onDispose { model.flushEdits() } }',
                     'model.update(key, next.text, deferred = true)', 'model.update(key, next, deferred = true)',
                     'input.selection.min', 'input.selection.max', 'text.replaceRange(start, end, token)',
                     '"{name}"', '"{content}"', '"{sendTime}"', '"{recallTime}"'):
        assert contract in editor, contract
    print('PASS mention/recall master gates, independent child editor scopes; no configuration reset; '
          'manual command save and deferred recall/cursor/flush retained (source contracts, not rendering)')

if __name__ == '__main__':
    check()
    check_mention_recall()
