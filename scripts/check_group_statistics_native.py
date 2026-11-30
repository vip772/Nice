"""Read-only verification of the complete 3180 APK statistics contracts and native layout IDs.
No Gradle/APK creation, device operation or ART/pixel acceptance.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = r'''import java.io.*;import java.util.*;
import com.android.tools.smali.dexlib2.*;import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
public final class StatisticsNativeContracts {
 public static void main(String[] args)throws Exception {
  var container=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.getDefault());
  Map<String,ClassDef> classes=new HashMap<>();
  for(String entry:container.getDexEntryNames())for(ClassDef type:container.getEntry(entry).getDexFile().getClasses())classes.put(type.getType(),type);
  String[][] contracts={
   {"Lcom/tencent/mm/ui/LauncherUI;","getCurrentFragmet()Lcom/tencent/mm/ui/MMFragment;","0"},
   {"Lcom/tencent/mm/ui/chatting/ChattingUI;","o7()Lcom/tencent/mm/ui/chatting/ChattingUIFragment;","0"},
   {"Lcom/tencent/mm/ui/chatting/ChattingUIFragment;","a1()V","0"},
   {"Lcom/tencent/mm/ui/chatting/ChattingUIFragment;","c1()V","0"},
   {"Lcom/tencent/mm/ui/chatting/ChattingUIFragment;","getStringExtra(Ljava/lang/String;)Ljava/lang/String;","0"},
   {"Lcom/tencent/mm/pluginsdk/ui/chat/ChattingUILayout;","onLayout(ZIIII)V","0"},
   {"Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;","onAttachedToWindow()V","0"},
   {"Lgp0/j1;","a()Z","1"}, {"Lb41/y1;","u()Ljava/lang/String;","1"},
   {"Lke5/a;","i(Landroid/content/Context;I)Landroid/graphics/drawable/Drawable;","1"}};
  for(String[] wanted:contracts){
   String owner=wanted[0];Method found=null;
   while(owner!=null&&classes.containsKey(owner)){
    ClassDef type=classes.get(owner);
    for(Method method:type.getMethods())if(method.toString().equals(owner+"->"+wanted[1])){found=method;break;}
    if(found!=null)break;owner=type.getSuperclass();
   }
   if(found==null)throw new AssertionError("Missing exact contract "+Arrays.toString(wanted));
   if(((found.getAccessFlags()&8)!=0)!=wanted[2].equals("1")||(found.getAccessFlags()&1024)!=0)throw new AssertionError("Wrong flags "+found);
   System.out.println("METHOD\t"+wanted[0]+"->"+wanted[1]+"\t"+found+"\t"+found.getAccessFlags());
   if(found.getName().equals("getCurrentFragmet")||found.getName().equals("o7")){
    for(Instruction instruction:found.getImplementation().getInstructions())if(instruction instanceof ReferenceInstruction ref)
     System.out.println("ACCESS\t"+found+"\t"+instruction.getOpcode()+"\t"+ref.getReference());
   }
  }
  ClassDef kernel=classes.get("Lgp0/j1;");Method storage=null;
  for(Method method:kernel.getMethods())if(method.getName().equals("x")&&method.getParameterTypes().isEmpty()&&(method.getAccessFlags()&8)!=0){if(storage!=null)throw new AssertionError("Ambiguous storage");storage=method;}
  if(storage==null)throw new AssertionError("Storage missing");
  ClassDef owner=classes.get(storage.getReturnType());Field database=null;
  for(Field field:owner.getFields())if(field.getName().equals("f")&&(field.getAccessFlags()&8)==0)database=field;
  if(database==null)throw new AssertionError("Database identity field missing");
  System.out.println("METHOD\tstorage\t"+storage+"\t"+storage.getAccessFlags());
  System.out.println("FIELD\t"+database);
 }
}'''

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk',type=Path,default=Path('/sdcard/Download/微信8078.apk'))
    parser.add_argument('--decoded',type=Path,default=Path('/sdcard/Download/wechat8078_decoded'))
    parser.add_argument('--parser-jar',type=Path,default=Path('/root/workspace/.apk-tools/jadx-1.5.6-o61rrh02/lib/jadx-1.5.6-all.jar'))
    parser.add_argument('--output',type=Path)
    args=parser.parse_args()
    assert args.apk.is_file() and args.parser_jar.is_file()
    with tempfile.TemporaryDirectory(prefix='nice-statistics-native-') as temporary:
        work=Path(temporary);source=work/'StatisticsNativeContracts.java';source.write_text(JAVA)
        subprocess.run(['javac','-cp',str(args.parser_jar),str(source)],check=True)
        result=subprocess.run(['java','-Xmx550m','-cp',str(work)+':'+str(args.parser_jar),'StatisticsNativeContracts',str(args.apk)],capture_output=True,text=True,check=True,timeout=150)
    public=args.decoded/'res/values/public.xml'
    values=ET.fromstring(public.read_bytes())
    ids={name:next(int(v.get('id'),16) for v in values if v.get('type')=='id' and v.get('name')==name) for name in ('obn','bki','k52')}
    android='{http://schemas.android.com/apk/res/android}'
    native_layouts={}
    for name in ('ss','bb','ba','bl'):
        path=args.decoded/'res/layout'/(name+'.xml');node=ET.fromstring(path.read_bytes())
        native_layouts[name]=hashlib.sha256(path.read_bytes()).hexdigest()
        if name=='bb':assert node.tag=='androidx.appcompat.widget.ActionBarContainer'
        if name=='ss':assert any(v.get(android+'id')=='@id/bki' for v in node.iter())
    report={'apk':args.apk.name,'apkSha256':hashlib.sha256(args.apk.read_bytes()).hexdigest(),
            'contracts':[line.split('\t') for line in result.stdout.splitlines()], 'ids':ids,
            'publicSha256':hashlib.sha256(public.read_bytes()).hexdigest(),'layouts':native_layouts,
            'scope':'Complete local 3180 APK declarations, inherited owners, static/instance flags and native resource IDs. Not ART/pixels/performance.'}
    if args.output:
        args.output.parent.mkdir(parents=True,exist_ok=True);args.output.write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n')
    print(result.stdout,end='')
    print('PASS complete 3180 statistics contracts, inherited signatures, identity getters and native title/content/footer IDs')

if __name__=='__main__':main()
