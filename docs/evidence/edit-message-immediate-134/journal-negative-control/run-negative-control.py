from pathlib import Path
import hashlib, json, os, subprocess, sys
ROOT=Path('/root/workspace/Nice')
sys.path.insert(0,str(ROOT/'scripts'))
from check_chat_records import prefix
import ast
WORK=Path('/tmp/nice134-journal-lock-negative-20261128')
assert not WORK.exists(), WORK
WORK.mkdir()
source=ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRepository.kt'
current=source.read_text()
save='''    ): EditMessageUpdate = backups.withEditLock {
        saveWithResultLocked(msgId, newReplyText, newQuotedText, expected)
    }

    private fun saveWithResultLocked(
        msgId: Long,
        newReplyText: String,
        newQuotedText: String,
        expected: WeChatMessage?
    ): EditMessageUpdate {
'''
restore='''    ): EditMessageUpdate = backups.withEditLock { restoreWithResultLocked(msgId, expected) }

    private fun restoreWithResultLocked(msgId: Long, expected: WeChatMessage?): EditMessageUpdate {
'''
assert current.count(save)==current.count(restore)==1
negative=current.replace(save,'    ): EditMessageUpdate {\n').replace(restore,'    ): EditMessageUpdate {\n')
original=WORK/'EditMessageRepository.kt'; original.write_text(negative)
compiled=Path('/tmp/nice-134-final-20261128-2046/chat')
current_classes=compiled/'current'; sdk=Path('/tmp/nice-134-final-20261128-2046/sdk')
forward=prefix(ROOT/'scripts/check_forward.py',lambda n:isinstance(n,ast.FunctionDef) and n.name=='run')
deps,libs=forward['deps'],forward['libs']
overlay=WORK/'classes'; overlay.mkdir()
compile_cp=':'.join(map(str,[current_classes,sdk,*deps]))
command=['java','-Xmx512m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-Xfriend-paths='+str(current_classes),'-classpath',compile_cp,'-d',str(overlay),str(original)]
with (WORK/'compile.log').open('x') as log:
    result=subprocess.run(command,cwd=ROOT,stdout=log,stderr=subprocess.STDOUT)
assert result.returncode==0, ('Negative-control compiler failure, not a regression result', result.returncode)
cp=':'.join(map(str,[compiled/'platform',compiled/'tests',overlay,current_classes,sdk,Path('/tmp/join-json-20240303.jar'),*deps]))
command=['java','-ea','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),'-Dnice.install.files='+str(WORK/'files'),'-cp',cp,'com.nice.mm.runtime.EditMessageRepairChecks','journal-concurrency']
with (WORK/'regression.log').open('x') as log:
    result=subprocess.run(command,cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,timeout=30)
text=(WORK/'regression.log').read_text()
expected='Save/restore must serialize the complete journal-CAS-cleanup operation, not only editor reads'
assert result.returncode==1 and expected in text, (result.returncode,text[-2000:])
assert source.read_text()==current, 'Production source changed during negative control'
record={'scope':'Two existing lock wrappers removed ONLY in temporary source; all other current production logic and the same final journal-concurrency regression retained','compilerExit':0,'regressionExit':result.returncode,'expectedFailure':expected,'productionUnchanged':True,'productionSha256':hashlib.sha256(current.encode()).hexdigest(),'negativeSha256':hashlib.sha256(negative.encode()).hexdigest(),'logSha256':hashlib.sha256((WORK/'regression.log').read_bytes()).hexdigest(),'status':'expected assertion reproduced; not ART/SQLite durability'}
(WORK/'result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(record,ensure_ascii=False))
