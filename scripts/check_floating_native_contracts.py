"""Revalidate floating extension declarations in the available retained 3180 DEX files.
No APK build or phone execution. Missing required declarations fail; sources are SHA256 recorded.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--dex',type=Path,default=Path('/tmp/wechat8078_dex'))
p.add_argument('--output',type=Path)
p.add_argument('--parser-jar',type=Path,default=Path('/root/workspace/.apk-tools/jadx-1.5.6-o61rrh02/lib/jadx-1.5.6-all.jar'))
a=p.parse_args()
methods=[
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingUILayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/ui/KeyboardLinearLayout;->onLayout(ZIIII)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingUILayout;->fitSystemWindows(Landroid/graphics/Rect;)Z',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->onAttachedToWindow()V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->C1(I)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->s2(IZI)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->Q(IZI)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->n2()V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getYFromBottom()I',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getKeyBordHeightPX()I',
'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->setPortHeighPx(I)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->b(IZII)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/b9;->v()V',
'Llv5/f0;->b(III)V',
'Lcom/tencent/mm/ui/tipsbar/ChatTipsBarGroup;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/ui/tipsbar/ChatTipsBarGroup;->setListViewPaddingTop(I)V',
'Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V',
'Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V',
'Lcom/tencent/mm/ui/tipsbar/n;->F()I',
'Lcom/tencent/mm/ui/conversation/ConvBoxServiceConversationUI;->onCreate(Landroid/os/Bundle;)V',
'Lcom/tencent/mm/ui/conversation/BaseConversationUI;->resumeMainFragment()V',
'Landroidx/appcompat/widget/ActionBarOverlayLayout;->setOverlayMode(Z)V',
]
code=r'''
import java.io.*;import java.util.*;import com.android.tools.smali.dexlib2.*;import com.android.tools.smali.dexlib2.iface.*;
public class FloatingNativeContracts {
 public static void main(String[] args)throws Exception {
  Map<String,String> wanted=new LinkedHashMap<>();for(String s:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0])))wanted.put(s,null);
  Set<String> wantedClasses=new HashSet<>();for(String s:wanted.keySet())wantedClasses.add(s.substring(0,s.indexOf("->")));
  for(int x=1;x<args.length;x++)for(ClassDef type:DexFileFactory.loadDexFile(new File(args[x]),Opcodes.getDefault()).getClasses()){
   if(!wantedClasses.contains(type.getType()))continue;
   List<String> fields=new ArrayList<>();for(Field f:type.getFields())fields.add(f.getName()+":"+f.getType());
   System.out.println("CLASS\t"+type.getType()+"\t"+String.join(",",type.getInterfaces())+"\t"+String.join(",",fields));
   for(Method m:type.getMethods())if(wanted.containsKey(m.toString())){
    if((m.getAccessFlags()&1024)!=0)throw new AssertionError("abstract target "+m);
    wanted.put(m.toString(),args[x]+"\t"+m.getAccessFlags());
   }
  }
  for(var row:wanted.entrySet()){
   if(row.getValue()==null)throw new AssertionError("Missing retained native contract "+row.getKey());
   System.out.println("METHOD\t"+row.getKey()+"\t"+row.getValue());
  }
 }
}
'''
dexes=sorted(a.dex.glob('*.dex'))
assert dexes,'retained DEX files required'
with tempfile.TemporaryDirectory(prefix='nice-floating-native-') as directory:
 out=Path(directory)
 (out/'FloatingNativeContracts.java').write_text(code)
 (out/'wanted.txt').write_text('\n'.join(methods))
 subprocess.run(['javac','-cp',str(a.parser_jar),str(out/'FloatingNativeContracts.java')],check=True)
 result=subprocess.run(['java','-Xmx450m','-cp',str(out)+':'+str(a.parser_jar),'FloatingNativeContracts',
                        str(out/'wanted.txt'),*map(str,dexes)],check=True,text=True,capture_output=True,timeout=90)
 entries=[]
 for line in result.stdout.splitlines():
  cells=line.split('\t')
  if cells[0]=='METHOD':entries.append({'descriptor':cells[1],'dex':Path(cells[2]).name,'flags':int(cells[3])})
  elif cells[0]=='CLASS':entries.append({'class':cells[1],'interfaces':cells[2].split(',') if cells[2] else [],'fields':cells[3].split(',') if len(cells)>3 and cells[3] else []})
 report={'scope':'Retained local 3180 DEX declarations; no ART or rendering acceptance',
         'sources':[{'name':d.name,'sha256':hashlib.sha256(d.read_bytes()).hexdigest()} for d in dexes],
         'contracts':entries}
 if a.output:
  a.output.parent.mkdir(parents=True,exist_ok=True)
  a.output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
 print(f'PASS {len(methods)} exact floating native contracts across {len(dexes)} available DEX files; declaration-only')
