"""Source guard for direct independent switches on the remove-restrictions page."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
ui = ROOT / "app/src/main/java/com/nice/mm/ui"
page = (ui / "ChatUtilityPages.kt").read_text()
body = page.split("internal fun RemoveRestrictionsPage(model: SettingsModel) {", 1)[1].split("@Composable", 1)[0]
for title, key in (("拦截正在输入上报", "TYPING"), ("移除通话媒体限制", "CALL_MEDIA"), ("移除转发限制", "FORWARD")):
    assert title in page and f"RemoveRestrictionsSettings.{key}" in page
assert body.count("Restriction.entries.forEach") == 1
assert body.count("FeatureSwitchCard(") == 1 and "model.value(entry.setting)" in body
assert "model.update(entry.setting, it)" in body and "!model.busy" in body
assert "summary = entry.detail" in body
assert "navigate(" not in body and "entry.segment" not in page
settings = (ROOT / "core/src/main/java/com/nice/mm/core/feature/RemoveRestrictionsSettings.java").read_text()
assert "List.of(TYPING, CALL_MEDIA, FORWARD)" in settings and settings.count("BackupPolicy.INCLUDE") == 1
routes = (ui / "FeatureScreens.kt").read_text()
assert "RemoveRestrictionsPage(model)" in routes and "RemoveRestrictionsSettings.ROUTE" in routes
print("PASS three independent saved switches render directly on the existing page; no child-entry navigation; original keys and backup policy retained")
