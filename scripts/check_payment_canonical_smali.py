"""Verify 3180 canonical preparation and transaction observation contracts; no native execution."""
from pathlib import Path
import argparse,hashlib,json
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--decoded',required=True,type=Path);a=p.parse_args()
checks={
'core/Handle': ['.method public acquireNativeConnectionHandle()J','->getNativeConnectionHandle(J)J','.method public static native isInTransaction(J)Z','.method public getDatabase()Lcom/tencent/wcdb/core/Database;', '.method public preparedWithMainStatement(Ljava/lang/String;)Lcom/tencent/wcdb/core/PreparedStatement;', '.method public preparedWithMainStatement(Lcom/tencent/wcdb/winq/Statement;)Lcom/tencent/wcdb/core/PreparedStatement;','->getMainStatement(J)J'],
'compat/SQLiteDatabase':['->mTransactionStack:Ljava/lang/ThreadLocal;','->getHandle(Z)Lcom/tencent/wcdb/core/Handle;','->preparedWithMainStatement(Lcom/tencent/wcdb/winq/Statement;)Lcom/tencent/wcdb/core/PreparedStatement;', '->preparedWithMainStatement(Ljava/lang/String;)Lcom/tencent/wcdb/core/PreparedStatement;'],
'compat/SQLiteStatement':['->mDB:Lcom/tencent/wcdb/core/Database;','->mSql:Ljava/lang/String;','execute(Lcom/tencent/wcdb/core/Handle;Landroid/os/CancellationSignal;)V']}
result=[]
for name,needles in checks.items():
 files=list(a.decoded.glob('smali*/com/tencent/wcdb/'+name+'.smali'));assert len(files)==1,name
 text=files[0].read_text()
 for needle in needles: assert needle in text,(name,needle)
 result.append({'class':name,'sha256':hashlib.sha256(files[0].read_bytes()).hexdigest(),'verified':needles})
root=Path(__file__).resolve().parents[1]
(root/'docs/evidence/auto-redpacket/canonical-signatures-3180.json').write_text(json.dumps(result,indent=2))
print('PASS: actual Handle pointer/native connection access, both canonical preparation overloads, compat thread-local stack and raw SQL receiver contracts; smali evidence only, native runtime deferred to item3')