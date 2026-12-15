"""Shared production group transaction/message adapters with both exact host message ABIs."""
from pathlib import Path
import subprocess
import tempfile
root=Path(__file__).resolve().parents[1]
source=root/'scripts/check_group_leave_sharing.py'
ns={'__file__':str(source),'__name__':'fixture_import'}
exec(compile(source.read_text(),str(source),'exec'),ns)
for modern in (False,True):
    fixtures=dict(ns['FIXTURES'])
    if modern:
        fixtures={name.replace('pc5/p35.java','gd5/e55.java').replace('pc5/k4.java','gd5/k4.java').replace('tn3/e5.java','gp3/e5.java'):
            text.replace('pc5.p35','gd5.e55').replace('pc5.k4','gd5.k4').replace('tn3.e5','gp3.e5').replace('package pc5;public class p35','package gd5;public class e55').replace('package pc5;public class k4','package gd5;public class k4').replace('package tn3;','package gp3;') for name,text in fixtures.items()}
    with tempfile.TemporaryDirectory(prefix='nice-group-sharing8080-') as tmp:
        work=Path(tmp);generated=[]
        for name,text in (fixtures|{'com/nice/mm/runtime/GroupLeaveSharingChecks.java':ns['DRIVER']}).items():
            path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);generated.append(path)
        runtime=root/'runtime/src/main/java/com/nice/mm/runtime'
        actual=list((root/'core/src/main/java').rglob('*.java'))
        actual += [runtime/name for name in ('SharedDatabaseWrites.java','SharedPaymentMessages.java','SharedChatBindings.java','SharedGroupTransactionTargets.java','host/payment/PaymentTransactionCapacity.java','host/payment/PaymentCommitBuffer.java','host/payment/PaymentSqlTransactions.java','host/payment/PaymentWhereIdentity.java','host/groupleave/GroupLeaveDatabaseObserver.java')]
        generated.append(root/'scripts/fixtures/group-roster/PlRoomCommitChecks.java')
        subprocess.run(['javac','--release','17','-d',tmp,*map(str,actual+generated)],check=True,timeout=120)
        for main in ('com.nice.mm.runtime.GroupLeaveSharingChecks','com.nice.mm.runtime.PlRoomCommitChecks'):
            subprocess.run(['java','-cp',tmp,main],check=True,timeout=60)
        print('PASS','3220 exact AddMsg ABI' if modern else '3180 retained sharing ABI',flush=True)
