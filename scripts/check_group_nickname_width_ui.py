#!/usr/bin/env python3
"""Source checks for the migrated group nickname width settings route."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "app/src/main/java/com/nice/mm/ui"


def read(path):
    return path.read_text(encoding="utf-8")


page = read(UI / "GroupNicknameWidthPage.kt")
screens = read(UI / "FeatureScreens.kt")
features = read(UI / "FeaturesPage.kt")
app = read(UI / "NiceApp.kt")
settings = read(ROOT / "core/src/main/java/com/nice/mm/core/feature/GroupNicknameWidthSettings.java")

assert "internal fun GroupNicknameWidthPage(model: SettingsModel)" in page
assert re.search(r"FeatureSwitchCard\([\s\S]*?model\.value\(S\.ENABLED\)[\s\S]*?model\.update\(S\.ENABLED, it\)", page)
assert "model.update(S.ENABLED, it)" in page
assert "verticalScroll(" not in page and "LazyColumn" not in page
assert "Modifier.fillMaxWidth().padding(vertical = 8.dp)" in page and "spacedBy(12.dp)" in page
assert re.search(
    r"if \(route == GroupNicknameWidthSettings\.ROUTE\) \{\s*GroupNicknameWidthPage\(model\)", screens
)
assert re.search(
    r"FeatureNavigationCard\(onClick = \{ navigate\(GroupNicknameWidthSettings\.ROUTE\) \}, modifier = Modifier\.fillMaxWidth\(\)\) \{\s*Column\(Modifier\.padding\(16\.dp\)\) \{\s*Text\(GroupNicknameWidthSettings\.TITLE, style = MaterialTheme\.typography\.titleMedium\)",
    screens,
), "Category entry must retain the established title-card dimensions"
assert re.search(
    r"featureRoute == GroupNicknameWidthSettings\.ROUTE(?:(?!->)[\s\S])*?->\s*Categories\.GROUP\.route", app
), "Back navigation must return the feature page to GROUP"
assert 'GROUP("群聊功能", "category-group", com.nice.mm.core.feature.FeatureCategory.GROUP)' in features
assert '"解除群成员昵称长度上限"' in settings and '"group-nickname-width"' in settings

print("PASS group nickname width Nice page, group card size, route and back navigation")
