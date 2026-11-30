"""Focused settings source contracts; not a rendered Compose/device layout test."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check_text_group():
    page = (ROOT / 'app/src/main/java/com/nice/mm/ui/TextColorPage.kt').read_text()
    before, branches = page.split('if (!messagePage) {', 1)
    group, detail = branches.split('} else {', 1)
    switch = 'PaymentSwitchRow(S.TITLE'
    assert switch not in before, 'Message switch must not be rendered before both branches'
    assert group.count(switch) == 1, 'Group must contain exactly one message text colour switch'
    assert detail.count(switch) == 1, 'Message detail must retain its own switch'
    assert group.count('PaymentSwitchRow(H.TITLE') == 1
    assert group.count('PaymentSwitchRow(com.nice.mm.core.feature.MessageBubbleSettings.TITLE') == 1
    assert group.index('MessageBubbleSettings.ROUTE') < group.index(switch) < group.index('navigate(S.ROUTE)')
    assert group.index('navigate(S.ROUTE)') < group.index('PaymentSwitchRow(H.TITLE') < group.index('navigate(H.ROUTE)')
    print('PASS single independent bubble/message/home switch with matching settings route; detail switch retained')


def check_floating_rows():
    page = (ROOT / 'app/src/main/java/com/nice/mm/ui/FloatingExtensionPage.kt').read_text()
    row = page.split('private fun FloatingFeatureRow(', 1)[1].split('@Composable', 1)[0]
    assert 'heightIn(min = 52.dp)' in row, 'Floating row must use compact 52dp minimum, not an 80dp padded switch'
    assert '.padding(horizontal = 16.dp)' in row and 'Modifier.padding(16.dp)' not in row
    assert 'OutlinedCard(onClick = openSettings' in row, 'Card must still open its settings'
    assert 'onCheckedChange = { model.update(enabledKey, it) }' in row
    assert page.count('FloatingFeatureRow(model, ') == 4
    assert 'navigate(Statistics.ROUTE)' in page and '"group-statistics" ->' in page
    print('PASS all four compact floating rows retain independent switches and settings navigation')


def check_avatar_row():
    page = (ROOT / 'app/src/main/java/com/nice/mm/ui/CustomAvatarPage.kt').read_text()
    group = page.split('if (route == S.GROUP_ROUTE) {', 1)[1].split('return', 1)[0]
    assert 'heightIn(min = 52.dp)' in group, 'Avatar entry must match the compact sibling feature rows'
    assert '.padding(horizontal = 16.dp)' in group and 'Modifier.padding(16.dp)' not in group
    assert 'OutlinedCard(onClick = { navigate(S.ROUTE) }' in group
    assert 'checked = model.value(S.ENABLED)' in group
    assert 'onCheckedChange = { model.update(S.ENABLED, it) }' in group
    assert group.count('heightIn(min = 52.dp)') == 2, 'Both avatar entries must keep the compact sibling size'
    assert 'navigate(com.nice.mm.core.feature.RoundAvatarSettings.ROUTE)' in group
    assert 'model.update(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED, it)' in group
    print('PASS both compact 52dp avatar entries retain independent switches and settings navigation')


if __name__ == '__main__':
    check_text_group()
    check_floating_rows()
    check_avatar_row()
