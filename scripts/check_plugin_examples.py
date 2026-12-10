"""Execute delivered scripts in the real interpreter; validate their captured SQL with SQLite.
API effects are recording doubles, no network/WeChat/UI/Android code execution is claimed.
"""
from pathlib import Path
import subprocess, tempfile, json, sqlite3, time
root=Path(__file__).resolve().parents[1]
android=Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
json_jar=Path('/tmp/join-json-20240303.jar')
java=list((root/'script-engine/src/main/java').rglob('*.java'))
java.extend([root/'runtime/src/main/java/com/nice/mm/runtime/plugin/HostScript.java',root/'runtime/src/main/java/com/nice/mm/runtime/plugin/PlMessageEvent.java',root/'runtime/src/test/java/com/nice/mm/runtime/plugin/PluginExampleChecks.java',root/'scripts/fixtures/plugin/b41/u1.java'])
java.extend((root/'examples/plugin-helper/src').rglob('*.java'))
with tempfile.TemporaryDirectory(prefix='nice-plugin-examples-') as tmp:
 cp=':'.join(map(str,[tmp,json_jar,android]))
 subprocess.run(['javac','--release','17','-cp',cp,'-d',tmp,*map(str,java)],check=True)
 captured=Path(tmp)/'queries.json'
 subprocess.run(['java','-Xmx128m','-cp',cp,'com.nice.mm.runtime.plugin.PluginExampleChecks',str(root),str(captured)],check=True,timeout=30)
 db=sqlite3.connect(':memory:')
 db.execute('CREATE TABLE message(msgId INTEGER,talker TEXT,content TEXT,isSend INTEGER,createTime INTEGER,type INTEGER)')
 queries=json.loads(captured.read_text())
 now=int(queries[0]["args"][-1])-100
 db.executemany('INSERT INTO message VALUES (?,?,?,?,?,?)',[(1,'group@chatroom','alice:\nhello',0,now,1),(2,'group@chatroom','answer',1,now,1),(3,'group@chatroom','alice:\n[image]',0,now,3),(4,'private','ignored',0,now,1),(5,'group@chatroom','system',0,now,10000)])
 queries=json.loads(captured.read_text())
 assert len(queries)==5,queries
 for item in queries:
  rows=db.execute(item['sql'],item['args']).fetchall()
  assert len(rows)<=item['max']
  if 'SUM(CASE' in item['sql']: assert rows==[(3,2)],rows
  if ' AS sender' in item['sql']: assert dict(rows)=={'alice':2,'self':1},rows
  if 'substr(content' in item['sql']: assert len(rows)==2,rows
 assert all(p.stat().st_size<=512*1024 for p in (root/'examples/plugins').glob('*/main.java'))
print('PASS captured example SQL on SQLite: group/time/system exclusion, self/received sender attribution, bounded ranking/type/hour/sample and helper Java signatures; no Gradle/APK or Dex/JNI device acceptance')