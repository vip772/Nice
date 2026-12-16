#!/usr/bin/env python3
"""Source-only UI, settings-draft, and route checks for group real-name tail."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "app/src/main/java/com/nice/mm/ui"
CORE_SETTINGS = ROOT / "core/src/main/java/com/nice/mm/core/feature/GroupRealNameTailSettings.java"


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def read(path):
    return path.read_text(encoding="utf-8")


page = read(UI / "GroupRealNameTailPage.kt")
screens = read(UI / "FeatureScreens.kt")
app = read(UI / "NiceApp.kt")
features = read(UI / "FeaturesPage.kt")
enabled = read(UI / "EnabledFeaturesPage.kt")
activity = read(ROOT / "app/src/main/java/com/nice/mm/MainActivity.kt")
settings = read(CORE_SETTINGS)

# The six source switches save immediately; all twelve text/color/weight values are drafts.
switches = (
    "ENABLED", "MESSAGE_QUERY", "VISIBLE_QUERY", "GLOBAL_PREFIX_ENABLED", "SHOW_GENDER", "SHOW_REGION"
)
for key in switches:
    row = "FeatureSwitchCard" if key == "ENABLED" else "PaymentSwitchRow"
    require(re.search(
        rf'{row}\([\s\S]*?model\.value\(S\.{key}\)[\s\S]*?model\.update\(S\.{key}, it\)', page
    ), f"{key} must be an immediate switch setting")
require(re.search(r'FeatureSwitchCard\([\s\S]*?model\.value\(S\.ENABLED\)[\s\S]*?model\.update\(S\.ENABLED, it\)', page),
        "ENABLED must be an immediate activation card setting")
require(page.count("FeatureSwitchCard(") == 1 and page.count("PaymentSwitchRow(") == 5,
        "the page must expose one activation card and five preference switches")

text_keys = ("GLOBAL_PREFIX", "GENDER_MALE_TEXT", "GENDER_FEMALE_TEXT", "GENDER_UNKNOWN_TEXT")
color_keys = ("TAIL_COLOR", "BRACKET_COLOR", "GENDER_COLOR", "REGION_COLOR")
weight_keys = ("TAIL_WEIGHT", "BRACKET_WEIGHT", "GENDER_WEIGHT", "REGION_WEIGHT")
for key in text_keys:
    require(re.search(rf"S\.{key} to S\.cleanText\(", page), f"{key} must be normalized in batch save")
for key in color_keys:
    require(re.search(rf"S\.{key} to S\.cleanColor\(", page), f"{key} must be normalized in batch save")
for key in weight_keys:
    require(re.search(rf"S\.{key} to S\.cleanWeight\(", page), f"{key} must be normalized in batch save")
require("model.updateAll(" in page, "drafts must save in one SettingsModel transaction")
require(page.count("PaymentChoiceRow(") == 4, "each color role must have one weight selector")
require("private val WEIGHTS = (1..9).map { (it * 100).toString() }" in page,
        "weight selector must offer 100..900 in 100-point steps")
require("onValueChange = { onChange(it.take(limit)) }" in page,
        "text drafts must honor the source length limits while editing")
require("S.cleanText(prefix, 8)" in page and all(f"S.cleanText({name}, 12)" in page
        for name in ("male", "female", "unknown")), "prefix and gender text limits must match the source")

# Empty source colors mean native-following: preview uses the live Nice primary but is never persisted.
require(len(re.findall(r"(?m)^\s*DraftColorEditor\(", page)) == 4,
        "tail, bracket, gender, and region color editors are required")
require("value = value.ifEmpty { previewColor }" in page, "empty colors need a non-empty editor preview")
require("defaultValue = previewColor" in page and "onRestoreDefault = { onDraftChange(\"\") }" in page,
        "restoring an empty color must clear the draft, not persist a preview")
require("onDraftChange(if (value.isEmpty() && cleaned == previewColor) \"\" else cleaned)" in page,
        "confirming an untouched preview must keep the native-following empty value")
require("colorStops = 2" in page and "collapseDuplicate = true" in page,
        "color editors must use the shared two-stop editor")
require("MaterialTheme.colorScheme.primary.toArgb()" in page,
        "preview fallback must follow the active Nice Material theme")

# Page content is inserted under the shared scrolling Page; no second viewport is allowed.
require("internal fun GroupRealNameTailPage(model: SettingsModel)" in page, "page entry point missing")
require("verticalScroll(" not in page and "LazyColumn" not in page and not re.search(r"\bPage\(", page),
        "feature page must not create a second Page/scroll viewport")
require("Modifier.fillMaxWidth().padding(vertical = 8.dp)" in page and "spacedBy(12.dp)" in page,
        "page content must follow the established compact feature-page spacing")

# Keep member-title as the first GROUP card; add the new page/card and return to GROUP.
require(re.search(
    r'if \(route == GroupRealNameTailSettings\.ROUTE\) \{\s*GroupRealNameTailPage\(model\)', screens
), "feature content must dispatch the registered route to the new page")
group = re.search(r"category == Categories\.GROUP\) \{([\s\S]*?)\n\s*\} else if \(category == Categories\.CHAT", screens)
require(group is not None, "group category card block missing")
group = group.group(1)
require(group.index("navigate(MemberTitleSettings.ROUTE)") < group.index("navigate(GroupRealNameTailSettings.ROUTE)"),
        "member-title must remain the first GROUP card")
require(group.index("navigate(GroupRealNameTailSettings.ROUTE)") < group.index("ConversationAnalysisSettings.ROUTE"),
        "new card must precede the existing analysis/history cards")
require("featureRoute == GroupRealNameTailSettings.ROUTE" in app and "-> Categories.GROUP.route" in app,
        "back from the new feature route must return to GROUP")

# Existing category/search/enabled/direct entry paths must all retain the registered route.
require('GROUP("群聊功能", "category-group", com.nice.mm.core.feature.FeatureCategory.GROUP)' in features, "group category route missing")
require("FeatureCatalog.search(normalizedQuery).forEach { feature ->" in features
        and "navigate(feature.route())" in features, "search must navigate through the feature route")
require("rowFeatures.forEach { feature ->" in enabled and "navigate(feature.route())" in enabled,
        "enabled catalog must navigate through the feature route")
require('getStringExtra("com.nice.mm.ROUTE")' in activity and "NiceApp(model, requestedRoute)" in activity,
        "direct route must reach NiceApp")

# Guard the upstream contract instead of silently duplicating or altering its settings schema.
for name in ("ENABLED", "MESSAGE_QUERY", "VISIBLE_QUERY", "GLOBAL_PREFIX_ENABLED", "SHOW_GENDER", "SHOW_REGION",
             *text_keys, *color_keys, *weight_keys):
    require(f" {name} = " in settings, f"settings schema no longer contains {name}")

print("PASS source-only: 6 immediate switches, 12 saved drafts, Nice color fallback, single scroll, and GROUP routes")
