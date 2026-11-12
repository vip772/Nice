"""Production broker and isolated worker lifecycle, deterministic Android doubles only."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
names=['PluginProtocol','PluginScript','IsolatedPluginService','PluginBrokerService','HostPluginRuntime','PluginOwner','PluginApi','HostScript']
java=[*list((root/'core/src/main/java').rglob('*.java')),*list((root/'script-engine/src/main/java').rglob('*.java'))]
java.extend(root/'runtime/src/main/java/com/nice/mm/runtime/plugin'/f'{name}.java' for name in names)
java.extend((root/'scripts/fixtures/plugin').rglob('*.java'))
java.extend(root/'runtime/src/test/java/com/nice/mm/runtime/plugin'/name for name in ['PluginServiceChecks.java','PluginHostChecks.java','HostScriptChecks.java'])
with tempfile.TemporaryDirectory(prefix='nice-plugin-service-') as tmp:
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,java)],check=True)
 subprocess.run(['java','-Xmx96m','-cp',tmp,'com.nice.mm.runtime.plugin.PluginHostChecks'],check=True,timeout=30)
 subprocess.run(['java','-Xmx96m','-cp',tmp,'com.nice.mm.runtime.plugin.HostScriptChecks'],check=True,timeout=30)
 for args in [[],['watchdog']]:
  subprocess.run(['java','-Xmx96m','-cp',tmp,'com.nice.mm.runtime.plugin.PluginServiceChecks',*args],check=True,timeout=30)
print('PASS service-body regression with real interpreter; Android Binder/UID/SELinux/kill behavior remains pending device validation')