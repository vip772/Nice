"""Verify the port's fixed declarations in the retained 3180 DEX. No host execution."""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
code = r'''
import java.io.*;import java.util.*;import org.jf.dexlib2.*;import org.jf.dexlib2.iface.*;
public class ChatContractChecks {
 public static void main(String[] args)throws Exception {
  Map<String,String> wanted=new LinkedHashMap<>();
  for(String line:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0])))if(!line.isBlank())wanted.put(line,"MISSING");
  for(int x=1;x<args.length;x++)for(ClassDef type:DexFileFactory.loadDexFile(new File(args[x]),Opcodes.getDefault()).getClasses()) {
   for(Method m:type.getMethods())if(wanted.containsKey(m.toString()))wanted.put(m.toString(),args[x]+" "+m.getAccessFlags());
  }
  for(var row:wanted.entrySet()){System.out.println(row.getKey()+" "+row.getValue());if(row.getValue().equals("MISSING"))throw new AssertionError(row.getKey());}
 }
}
'''
methods = [
 'Lcom/tencent/mm/ui/chatting/component/cn;->u0(I)V',
 'Lcom/tencent/mm/ui/transmit/SelectConversationUI;->s8(Z)Z',
 'Lcom/tencent/mm/ui/mvvm/MvvmContactListUI;->onCreate(Landroid/os/Bundle;)V',
 'Lsr5/d5;->F7()Lof5/a;', 'Lao5/o;->getIntent()Landroid/content/Intent;',
 'Lcom/tencent/mm/sdk/event/IEvent;->e()Z',
 'Lcom/tencent/mm/ui/chatting/viewitems/nq;->g(Lgk5/d;Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/plugin/msgquote/model/MsgQuoteItem;)Z',
 'Lcom/tencent/mm/ui/MMFragmentActivity;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z',
 'Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;',
 'Lcom/tencent/mm/plugin/messenger/foundation/h2;->ej()Lcom/tencent/mm/storage/l4;',
 'Lcom/tencent/mm/plugin/messenger/foundation/h2;->lj()Lcom/tencent/mm/storage/f9;',
 'Lcom/tencent/mm/storage/l4;->b0(Ljava/lang/String;)Z',
 'Lcom/tencent/mm/storage/f9;->Za(Ljava/lang/String;)Ljava/lang/String;',
 'Lcom/tencent/mm/storage/f9;->O3(Ljava/lang/String;J)Lcom/tencent/mm/storage/e9;',
 'Lcom/tencent/mm/storage/f9;->Ic(JLcom/tencent/mm/storage/e9;)I',
]
methods += ['Lpq/b;->'+signature for signature in (
 'C(Landroid/content/Context;)Z',
 'D(Landroid/content/Context;Landroid/content/DialogInterface$OnClickListener;)Z',
 'e(Landroid/content/Context;)Z',
 'f(Landroid/content/Context;Landroid/content/DialogInterface$OnClickListener;)Z',
 'h(Landroid/content/Context;ZLandroid/content/DialogInterface$OnClickListener;)Z',
 'i(Landroid/content/Context;ZLandroid/os/Bundle;)Z',
 'v(Landroid/content/Context;)Z',
 'w(Landroid/content/Context;Landroid/content/DialogInterface$OnClickListener;)Z', 'H()Z')]
libs='/tmp/smali-tools/*'
dexes=sorted(Path('/tmp/wechat8078_dex').glob('*.dex'))
assert len(dexes)==17
with tempfile.TemporaryDirectory(prefix='nice-chat-contract-') as directory:
 p=Path(directory);(p/'ChatContractChecks.java').write_text(code);(p/'wanted.txt').write_text('\n'.join(methods))
 subprocess.run(['javac','-cp',libs,str(p/'ChatContractChecks.java')],check=True)
 subprocess.run(['java','-Xmx450m','-cp',str(p)+':'+libs,'ChatContractChecks',str(p/'wanted.txt'),*map(str,dexes)],check=True,timeout=90)
print('PASS 24 exact native contracts for 3180; declaration checks, not ART or device execution')
