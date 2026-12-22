"""Initial source guardrails, not a complete semantic architecture audit."""
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
from feature_guardrails import check as check_features
check_features(root)
subprocess.run(["python3", str(root / "scripts/check_offline_license.py")], check=True)
# Compatibility decisions must stay in registered adapters; inspect new files too, without a baseline.
subprocess.run(['python3', str(root / 'scripts/check_host_version_leaks.py')], check=True)
runtime_manifest = ET.parse(root/'runtime/src/main/AndroidManifest.xml').getroot()
assert any(node.get('{http://schemas.android.com/apk/res/android}name') == 'android.permission.POST_NOTIFICATIONS' for node in runtime_manifest.findall('uses-permission')), 'Runtime notification capability requires merged permission declaration'
for p in root.rglob('*.xml'):
    if 'build' not in p.parts:
        ET.parse(p)
for module in ['runtime','core']:
    for p in (root/module).rglob('*'):
        if p.suffix in {'.java','.kt','.kts'}:
            text=p.read_text()
            assert not re.search(r'androidx\.compose|com\.nice\.mm\.ui|project\(":app"\)',text),p
for p in root.rglob('*'):
    if p.suffix in {'.java','.kt'} and 'build' not in p.parts:
        text=p.read_text()
        assert 'getSharedPreferences(' not in text and 'PreferenceManager' not in text,p
assert 'applicationId = "com.nice.mm"' in (root/'app/build.gradle.kts').read_text()
for p in (root/'app/src/main/res').glob('mipmap-anydpi-*/*.xml'):
    assert '@drawable/ic_launcher_foreground' in p.read_text(),p
# Hidden-entry updates must reach existing native owners after registry activation.
host_runtime = (root/'runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java').read_text()
assert host_runtime.index('features.apply(configuration, environment);') < host_runtime.index(
    'com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(configuration);') < host_runtime.index(
    'paymentEpoch = nextPaymentEpoch;'), 'Hidden-entry hot updates must follow feature activation'
sources=list((root/'core/src').rglob('*.java'))
with tempfile.TemporaryDirectory(prefix='nice-check-') as output:
    subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',output,*map(str,sources)],check=True)
    for suite in ['OfflineLicenseDeadlineChecks','AuthorizationGateChecks','HostBuildChecks','FeatureCapabilityChecks','SnsCardSettingChecks','RedPacketDetailsSettingChecks','HomeCapsuleSettingChecks','NewGroupMuteChecks','ConfigForwardChecks','DisableHotUpdateChecks','VoiceTransferSettingChecks','FakeVoiceDurationSettingChecks','VoiceExtensionSettingChecks','ChatToolbarSettingChecks','FakeScanCameraSettingChecks','DexExactMethodsChecks','DpiSettingChecks','BehaviorOptimizationChecks','GroupRenameMonitorChecks','GroupLeaveMonitorSettingChecks','FriendDirectSettingChecks','GroupMemberHistoryChecks','GroupNicknameWidthChecks','MessageMenuGridSettingChecks','MeEntryVisibilitySettingChecks','CustomNotificationSettingChecks','RoundAvatarSettingChecks','CustomFriendAvatarSettingChecks','MessageBubbleSettingChecks','HomeTextColorSettingChecks','ChatTimeStyleSettingChecks','FloatingHomeBarSettingChecks','FloatingExtensionSettingChecks','FloatingGroupStatisticsSettingChecks','MonetSettingChecks','ChatUtilitySettingChecks','ConversationAnalysisSettingChecks','SnsRecallChecks','TaskOwnerChecks','PinnedGroupSettingChecks','SnsFakeSettingChecks','HomeSideSettingChecks','HomeExtensionSettingChecks','QuickTerminateSettingChecks','QuickSettingsSettingChecks','GameEmojiSettingChecks','CoreChecks','FrameworkChecks','UiFoundationChecks','HalfAlbumCatalogChecks','ControlChecks','SharedChecks','FeatureFoundationChecks','FeatureSelectionChecks','CustomBalanceSettingChecks','ProfileExtensionSettingChecks','MessageDetailsSettingChecks','MessageTextColorSettingChecks','MediaSettingChecks','SwipeQuoteSettingChecks','FeatureContextChecks','MentionChecks','SpecifiedMentionChecks','AntiRecallChecks','HostFoundationChecks','KeyedCallbackChecks','PaymentSettingChecks', 'PaymentTransactionChecks', 'PaymentStatisticsChecks', 'PaymentStatRecoveryChecks', 'BoundedStateChecks','PluginCatalogChecks','PluginManagementChecks']:
        subprocess.run(['java','-cp',output,'com.nice.mm.core.'+suite],check=True)
print('PASS: XML, application identity and initial source boundary guardrails')

assert 'io.github.libxposed:api:102.0.0' in (root/'runtime/build.gradle.kts').read_text()
for p in (root/'runtime/src').rglob('*.java'):
    assert 'de.robv.android.xposed' not in p.read_text(),p

manifest = ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
android = '{http://schemas.android.com/apk/res/android}'
categories = [node.get(android+'name') for node in manifest.iter('category')]
assert 'android.intent.category.LAUNCHER' not in categories
assert 'de.robv.android.xposed.category.MODULE_SETTINGS' not in categories
assert not (root/'runtime/src/main/java/com/nice/mm/runtime/features/KeepScreenOnFeature.java').exists()
print('PASS: no launcher or LSP settings entry, retired sample feature')

subprocess.run(["python3", str(root / "scripts/check_recall_views.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_host_session.py")], check=True)

subprocess.run(["python3", str(root / "scripts/check_payment_java_syntax.py")], check=True)

# Keep pure-Java member-title regressions in the existing architecture check entrypoint.
for suite in ("check_member_title_core.py", "check_member_title_protocol.py", "check_member_title_database.py",
              "check_monet_policy.py", "check_monet_drawables.py", "check_monet.py"):
    subprocess.run(["python3", str(root / "scripts" / suite)], check=True)

# Check page scroll ownership and shared home title ownership with JDK-only fixtures.
subprocess.run(["python3", str(root / "scripts/check_member_title_page.py"), "--source-only"], check=True)
subprocess.run(["python3", str(root / "scripts/check_real_name_tail_page.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_group_nickname_width_ui.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_home_scroll_title.py")], check=True)

# Keep dependency compatibility regressions in the existing CI/JDK-only entrypoint.
subprocess.run(["python3", str(root / "scripts/check_android_dependency_metadata.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_home_bar_resolver.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_settings_rows.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_remove_restrictions_ui.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_settings_editor_visibility.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_avatar_menu_sql.py")], check=True)
subprocess.run(["python3", str(root / "scripts/check_home_bar_content.py"), "--source-only"], check=True)
subprocess.run(["python3", str(root / "scripts/check_home_bar_draw.py"), "--source-only"], check=True)
subprocess.run(["python3", str(root / "scripts/check_home_bar_backdrop.py"), "--source-only"], check=True)

# Exercise the production binding table so incomplete feature registrations fail in CI.
subprocess.run(["python3", str(root / "scripts/check_feature_bindings.py")], check=True)

# Retain source-equivalent statistics SQL and bounded scratch/cursor regressions in CI.
subprocess.run(["python3", str(root / "scripts/check_group_statistics_data.py")], check=True)

# Hidden-entry semantics and lifecycle use explicit Android/3180 doubles without an SDK.
subprocess.run(["python3", str(root / "scripts/check_entry_visibility.py")], check=True)

# Keep reviewed menu-create owner/ordering and Nice source wiring in JDK-only CI.
for suite in ("sharing", "static"):
    subprocess.run(["python3", str(root / "scripts/check_message_menu_grid.py"), "--suite", suite], check=True)

# Friend-direct query semantics stay in the same JDK/SQLite check entrypoint.
subprocess.run(["python3", str(root / "scripts/check_friend_direct.py")], check=True)
