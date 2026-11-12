"""Real interpreted plugin behavior and process termination boundary; no Gradle/APK."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
sources=[*list((root/'script-engine/src/main/java').rglob('*.java')),root/'runtime/src/main/java/com/nice/mm/runtime/plugin/PluginScript.java',root/'runtime/src/test/java/com/nice/mm/runtime/plugin/PluginScriptChecks.java']
with tempfile.TemporaryDirectory(prefix='nice-script-') as tmp:
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-Xmx96m','-cp',tmp,'com.nice.mm.runtime.plugin.PluginScriptChecks'],check=True,timeout=30)
 loop=subprocess.Popen(['java','-Xmx64m','-cp',tmp,'com.nice.mm.runtime.plugin.PluginScriptChecks','loop'],stdout=subprocess.PIPE,stderr=subprocess.PIPE)
 try:
  try:loop.communicate(timeout=2);raise AssertionError('Expected a non-cooperative loop')
  except subprocess.TimeoutExpired:loop.kill();loop.communicate(timeout=3)
  assert loop.returncode!=0
 finally:
  if loop.poll() is None:loop.kill();loop.wait()
 print('PASS non-cooperative real BeanShell loop terminates with its process; JVM process boundary is not Android isolated-service acceptance')
