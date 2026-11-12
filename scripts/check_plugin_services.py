"""Production broker and isolated worker lifecycle, deterministic Android doubles only."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
names=['PluginProtocol','PluginScript','IsolatedPluginService','PluginBrokerService','HostPluginRuntime','PluginOwner','PluginApi','HostScript','PluginData','PluginFiles','PluginHttp','PluginUi','PluginCode','PluginMenus','PluginMessages','PluginManagement']
java=[*list((root/'core/src/main/java').rglob('*.java')),*list((root/'script-engine/src/main/java').rglob('*.java'))]
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/plugin'/f'{name}.java' for name in names)
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/host'/f'{name}.java' for name in ['HostDirectory','RoomMemberNames','HostEnvironment','HostLocators','DexKitBackend'])
java.append(root/'runtime/src/main/java/com/nice/mm/runtime/config/ContactDirectoryProtocol.java')
fixtures=list((root/'scripts/fixtures/plugin').rglob('*.java'))
ui=root/'scripts/fixtures/plugin/com/nice/mm/runtime/platform/FeatureUi.java'
java.append(ui)
tests=list(root/'runtime/src/test/java/com/nice/mm/runtime/plugin'/name for name in ['PluginServiceChecks.java','PluginHostChecks.java','HostScriptChecks.java','PluginCapabilitiesChecks.java','PluginBoundaryChecks.java','PluginManagementChecks.java'])
deps=['/usr/lib/android-sdk/platforms/android-36/android.jar','/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar',str(next(Path('/root/.gradle/caches').glob('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')))]
with tempfile.TemporaryDirectory(prefix='nice-plugin-service-') as tmp:
 subprocess.run(['javac','--release','17','-cp',':'.join(deps),'-d',tmp,*map(str,java),*map(str,fixtures),*map(str,tests)],check=True)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginHostChecks'],check=True,timeout=30)
 subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.HostScriptChecks'],check=True,timeout=30)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginCapabilitiesChecks'],check=True,timeout=45)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginBoundaryChecks'],check=True,timeout=45)
 subprocess.run(['java','-Xmx128m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginManagementChecks'],check=True,timeout=45)
 for args in [[],['watchdog']]:
  subprocess.run(['java','-Xmx96m','-cp',':'.join([tmp,*deps]),'com.nice.mm.runtime.plugin.PluginServiceChecks',*args],check=True,timeout=30)
print('PASS service-body regression with real interpreter; Android Binder/UID/SELinux/kill behavior remains pending device validation')