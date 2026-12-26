"""Production broker and isolated worker lifecycle with explicit Android/host-identity doubles.

HostEnvironment supplies a reviewed-profile fixture, not APK/loader recognition evidence;
production capture and unknown-build refusal are covered by check_host_build.py separately.
"""
from pathlib import Path
import subprocess,sys,tempfile
from check_message_menu_grid import kotlin_environment
from check_group_leave_sharing import FIXTURES as roster_fixtures
profiles = ('profile-3180', 'profile-3220', 'profile-3220-candidate')
if sys.argv[1:] not in ([], ['room-directory'], ['room-history']) and not (len(sys.argv)==2 and sys.argv[1] in profiles):
 raise SystemExit('Usage: check_plugin_services.py [room-directory|room-history|profile-3180|profile-3220[-candidate]]')
profile = sys.argv[1] if len(sys.argv)==2 and sys.argv[1] in profiles else None
room_only = sys.argv[1:] == ['room-directory']
root=Path(__file__).resolve().parents[1]
names=['PluginProtocol','PluginScript','IsolatedPluginService','PluginBrokerService','HostPluginRuntime','PluginOwner','PluginApi','HostScript','PlDelayQueue','PlMessageEvent','PlStoredMessageEvent','PlStoredMessageTap','PlRoomHistory','PlRoomJoinNames','PlScriptCompatibility','PlClientVersion','PlChatTarget','PlScriptAudio','PlAacEncoder','PlPlusMenus','PlPlusIcon','PlFavoriteReader','PlFavoriteValues','PlScriptSettings','PlScriptHttp','PlScriptNotice','PlScriptText','PluginData','PluginFiles','PluginHttp','PluginUi','PluginCode','PluginMenus','PluginMessages','PluginManagement']
java=[*list((root/'core/src/main/java').rglob('*.java')),*list((root/'script-engine/src/main/java').rglob('*.java'))]
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/plugin'/f'{name}.java' for name in names)
java.append(root/'runtime/src/main/java/com/nice/mm/runtime/PlusMenuRowStamp.java')
# HostEnvironment is the explicit reviewed-profile fixture below; keep the real
# HostLocators admission and HostDirectory reflection/database adapter under test.
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/host'/f'{name}.java' for name in ['HostDirectory','RoomMemberNames','HostLocators','DexKitBackend','ColdStartDexIndex'])
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/host/versions'/version/'HostBuildEvidence.java'
            for version in ('v8078', 'v8080'))
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/config'/f'{name}.java'
            for name in ('ContactDirectoryProtocol', 'EmojiChoiceProtocol'))
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/platform'/f'{name}.java' for name in ['HostRecoverySignals','MessageStorage'])
java.extend(root/'runtime/src/main/java'/name for name in ['t/mma/hooks/api/model/ContactLabelBean.java',
    'me/hd/wauxv/plugin/api/callback/PluginCallBack.java','me/hd/wauxv/data/bean/info/GroupInfo.java',
    't/mma/hooks/api/model/WeChatContact.java','me/hd/wauxv/data/bean/info/FriendInfo.java'])
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime'/name for name in (
    'host/versions/HostBuildProfiles.java',
    'host/groupleave/GroupLeaveDatabaseObserver.java', 'host/payment/PaymentWhereIdentity.java',
    'host/payment/PaymentCommitBuffer.java', 'host/payment/PaymentSqlTransactions.java',
    'host/payment/PaymentTransactionCapacity.java'))
fixtures=list((root/'scripts/fixtures/plugin').rglob('*.java'))
ui=root/'scripts/fixtures/plugin/com/nice/mm/runtime/platform/FeatureUi.java'
java.append(ui)
tests=list(root/'runtime/src/test/java/com/nice/mm/runtime/plugin'/name for name in ['PluginServiceChecks.java','PluginHostChecks.java','HostScriptChecks.java','PlDelayChecks.java','PlUtilityChecks.java','PlMediaDecodeChecks.java','PlAacEncoderChecks.java','PlM4aEncoderChecks.java','PlContainerTranscodeChecks.java','PlGroupMembersChecks.java','PlChatTargetChecks.java','PlContactProfileChecks.java','PlClientVersionChecks.java','PlAvatarUrlChecks.java','PlContactLabelChecks.java','PlUnreadChecks.java','PlFavoriteChecks.java','PlContactDirectoryChecks.java','PlGroupDirectoryChecks.java','PlHttpChecks.java','PlNoticeChecks.java','PlTextChecks.java','PluginCapabilitiesChecks.java','PluginBoundaryChecks.java','PluginManagementChecks.java'])

model = root/'runtime/src/main/java'
bean = model/'me/hd/wauxv/data/bean/MsgInfoBean.java'
values = [model/name for name in ('t/mma/hooks/api/model/WeChatMessageTypes.kt', 't/mma/hooks/api/model/WeChatMessage.kt',
                                  't/mma/hooks/items/script/ScriptMessageBean.kt')]
java.extend([model/'com/nice/mm/runtime/plugin'/f'{name}.java' for name in ('PlMenuMessageReader','PlMessageMenus')])
java.append(model/'com/nice/mm/runtime/host/swipe/WeChatStoredMsgSource.java')
compiler,stdlib = kotlin_environment(Path('/tmp/pl-kotlin-libs'))
deps=['/usr/lib/android-sdk/platforms/android-36/android.jar',*map(str,stdlib),str(next(Path('/root/.gradle/caches').glob('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')))]
with tempfile.TemporaryDirectory(prefix='nice-plugin-service-') as tmp:
 generated = Path(tmp)/'roster-fixtures'
 for name, content in roster_fixtures.items():
  if name == 'android/content/ContentValues.java' or name.startswith(('com/tencent/wcdb/compat/', 'com/tencent/wcdb/core/', 'com/tencent/wcdb/winq/')):
   if (root/'scripts/fixtures/plugin'/name).exists(): continue
   path = generated/name
   path.parent.mkdir(parents=True, exist_ok=True)
   path.write_text(content, encoding='utf8')
   fixtures.append(path)
 cp = ':'.join([tmp,*deps])
 if profile:
  from plugin_profile_fixtures import prepare, verify
  java.extend(model/'com/nice/mm/runtime'/name for name in (
      'features/plugin/ScriptPluginFeature.java', 'plugin/PluginResumeEvents.java',
      'host/payment/PaymentMessagePayload.java', 'host/versions/HostCapabilityManifest.java'))
  fixtures,tests = prepare(root,Path(tmp),fixtures,tests,profile)
 subprocess.run(['javac','--release','17','-d',tmp,str(bean)],check=True)
 subprocess.run(['java','-Xmx320m','-cp',':'.join(map(str,compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                 '-jvm-target','17','-no-stdlib','-no-reflect','-classpath',cp,'-d',tmp,*map(str,values)],check=True,timeout=55)
 subprocess.run(['javac','--release','17','-cp',cp,'-d',tmp,*map(str,java),*map(str,fixtures),*map(str,tests)],check=True)
 if profile:
  verify(cp,Path(tmp),profile)
  raise SystemExit(0)
 if room_only:
  for test, args in [('PluginCapabilitiesChecks', ['room-directory']), ('PlTextChecks', [])]:
   subprocess.run(['java','-Xmx128m','-cp',cp,f'com.nice.mm.runtime.plugin.{test}',*args],check=True,timeout=45)
  raise SystemExit(0)
 if sys.argv[1:] == ['room-history']:
  for test, args in [('PluginHostChecks', ['room-history']), ('PluginHostChecks', ['stored-messages']),
                     ('PluginCapabilitiesChecks', ['room-directory']), ('PlTextChecks', [])]:
   subprocess.run(['java','-Xmx128m','-cp',cp,f'com.nice.mm.runtime.plugin.{test}',*args],check=True,timeout=50)
  raise SystemExit(0)
 # The legacy capability cases inject AacCodec directly. This separate run loads the real
 # codec adapter instead; only Android MediaCodec/MediaExtractor/MediaMuxer are doubles.
 real_audio = str(Path(tmp)/'real-audio')
 subprocess.run(['javac','--release','17','-cp',f'{deps[0]}:{tmp}','-d',real_audio,
                 str(model/'me/yun/silk/AacCodec.java')],check=True,timeout=30)
 subprocess.run(['java','-Xmx96m','-cp',f'{real_audio}:{cp}',
                 'com.nice.mm.runtime.plugin.HostScriptChecks','container-transcode'],check=True,timeout=55)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginHostChecks','stored-messages'],check=True,timeout=30)
 subprocess.run(['java','-Xmx128m','-cp',cp,'com.nice.mm.runtime.plugin.PluginHostChecks','room-history'],check=True,timeout=50)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginHostChecks'],check=True,timeout=30)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.HostScriptChecks'],check=True,timeout=30)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginCapabilitiesChecks'],check=True,timeout=45)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginBoundaryChecks'],check=True,timeout=45)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginManagementChecks'],check=True,timeout=45)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PlHttpChecks'],check=True,timeout=55)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PlNoticeChecks'],check=True,timeout=55)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PlTextChecks'],check=True,timeout=55)
 for args in [[],['watchdog']]:
  subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginServiceChecks',*args],check=True,timeout=30)
print('PASS service-body regression with real interpreter; Android Binder/UID/SELinux/kill behavior remains pending device validation')
