"""Verify floating native methods, fields and accessor bodies in a complete 3180 or 3220 APK.
No APK build or phone execution. A partial --dex directory must contain every contract.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
source = p.add_mutually_exclusive_group()
source.add_argument('--dex', type=Path, help='Complete directory of extracted DEX files')
source.add_argument('--apk', type=Path, help='Existing host APK; read only, default local 3180 APK')
p.add_argument('--profile', choices=('3180', '3220'), default='3180')
p.add_argument('--output', type=Path)
p.add_argument('--parser-jar', type=Path, default=Path('/root/workspace/.apk-tools/jadx-1.5.6-o61rrh02/lib/jadx-1.5.6-all.jar'))
a = p.parse_args()
modern = a.profile == '3220'
if modern and not (a.apk or a.dex):
    p.error('Provide the 3220 APK or DEX directory for --profile 3220')
methods = [
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingUILayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/ui/KeyboardLinearLayout;->onLayout(ZIIII)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingUILayout;->fitSystemWindows(Landroid/graphics/Rect;)Z',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->onAttachedToWindow()V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->{"r1" if modern else "C1"}(I)V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->{"f2" if modern else "s2"}(IZI)V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->{"g2" if modern else "u2"}(ZLjava/lang/Runnable;I)V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->{"h2" if modern else "v2"}(ZLjava/lang/Runnable;)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->Q(IZI)V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->{"a2" if modern else "n2"}()V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getYFromBottom()I',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getPanelType()I',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getKeyBordHeightPX()I',
'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->setPortHeighPx(I)V',
f'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->{"c" if modern else "b"}(IZII)V',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->getInterTranslationY()I',
f'Lcom/tencent/mm/pluginsdk/ui/chat/{"t8" if modern else "b9"};->v()V',
f'L{"gw5" if modern else "lv5"}/f0;->b(III)V',
'Lcom/tencent/mm/ui/tipsbar/ChatTipsBarGroup;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V',
'Lcom/tencent/mm/ui/tipsbar/ChatTipsBarGroup;->setListViewPaddingTop(I)V',
'Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V',
'Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V',
f'Lcom/tencent/mm/ui/tipsbar/n;->{"E" if modern else "F"}()I',
'Lcom/tencent/mm/ui/conversation/ConvBoxServiceConversationUI;->onCreate(Landroid/os/Bundle;)V',
'Lcom/tencent/mm/ui/conversation/BaseConversationUI;->resumeMainFragment()V',
'Landroidx/appcompat/widget/ActionBarOverlayLayout;->setOverlayMode(Z)V',
'Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getNavigationBarBackgroundColor()I',
'Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setNavigationBarBackgroundColor(I)V',
]
fields = [
'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;',
'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->p0:I',
'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->W:Z',
'Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->m:I',
'Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->C:I',
]
code = r'''
import java.io.*;import java.util.*;
import com.android.tools.smali.dexlib2.*;import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
public class FloatingNativeContracts {
 public static void main(String[] args)throws Exception {
  Map<String,String> wanted=new LinkedHashMap<>(),fields=new LinkedHashMap<>();
  for(String s:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0])))wanted.put(s,null);
  for(String s:java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[1])))fields.put(s,null);
  Set<String> wantedClasses=new HashSet<>();for(String s:wanted.keySet())wantedClasses.add(s.substring(0,s.indexOf("->")));
  String wrapper="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;";
  String color=wrapper+"->C:I";
  String panelType="Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I";
  for(int x=2;x<args.length;x++){
   var container=DexFileFactory.loadDexContainer(new File(args[x]),Opcodes.getDefault());
   for(String entry:container.getDexEntryNames())for(ClassDef type:container.getEntry(entry).getDexFile().getClasses()){
    if(!wantedClasses.contains(type.getType()))continue;
    if(type.getType().equals(wrapper)&&!"Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;".equals(type.getSuperclass()))
     throw new AssertionError("Invalid edge wrapper parent");
    List<String> declared=new ArrayList<>();for(Field f:type.getFields()){
     declared.add(f.getName()+":"+f.getType());
     if(fields.containsKey(f.toString())){
      if((f.getAccessFlags()&8)!=0)throw new AssertionError("Static field "+f);
      fields.put(f.toString(),args[x]+"!"+entry);
     }
    }
    System.out.println("CLASS\t"+type.getType()+"\t"+String.join(",",type.getInterfaces())+"\t"+String.join(",",declared));
    for(Method m:type.getMethods())if(wanted.containsKey(m.toString())){
     if((m.getAccessFlags()&(1024|8))!=0)throw new AssertionError("Abstract/static target "+m);
     if(wanted.get(m.toString())!=null)throw new AssertionError("Duplicate native target "+m);
     wanted.put(m.toString(),args[x]+"!"+entry+"\t"+m.getAccessFlags());
     if(type.getType().equals(wrapper)||m.getName().equals("getPanelType")){
      String target=type.getType().equals(wrapper)?color:panelType;
      List<Opcode> ops=new ArrayList<>();List<String> refs=new ArrayList<>();
      for(Instruction i:m.getImplementation().getInstructions()){
       ops.add(i.getOpcode());
       if(i instanceof ReferenceInstruction r && r.getReference() instanceof FieldReference f)refs.add(f.toString());
      }
      var expected=m.getName().startsWith("get")?List.of(Opcode.IGET,Opcode.RETURN):List.of(Opcode.IPUT,Opcode.RETURN_VOID);
      if(!ops.equals(expected)||!refs.equals(List.of(target)))throw new AssertionError("Unexpected native accessor "+m+ops+refs);
      System.out.println("ACCESS\t"+m+"\t"+target);
     }
     if(m.getName().equals("s2")||m.getName().equals("f2")){
      boolean updatesType=false;
      for(Instruction i:m.getImplementation().getInstructions())
       if(i.getOpcode()==Opcode.IPUT && i instanceof ReferenceInstruction r && panelType.equals(r.getReference().toString()))
        updatesType=true;
      if(!updatesType)throw new AssertionError("Panel switch does not update getPanelType: "+m);
     }
     if(m.getName().equals("setPortHeighPx")){
      Set<String> writes=new HashSet<>();
      for(Instruction i:m.getImplementation().getInstructions())if(i.getOpcode().name().startsWith("IPUT")&&i instanceof ReferenceInstruction r)
       writes.add(r.getReference().toString());
      if(!writes.contains("Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->p0:I")||!writes.contains("Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->W:Z"))
       throw new AssertionError("Unexpected AppPanel port height writes "+writes);
     }
    }
   }
  }
  for(var row:wanted.entrySet()){
   if(row.getValue()==null)throw new AssertionError("Missing native method; use complete APK/DEX: "+row.getKey());
   System.out.println("METHOD\t"+row.getKey()+"\t"+row.getValue());
  }
  for(var row:fields.entrySet()){
   if(row.getValue()==null)throw new AssertionError("Missing native field "+row.getKey());
   System.out.println("FIELD\t"+row.getKey()+"\t"+row.getValue());
  }
 }
}
'''
inputs = sorted(a.dex.glob('*.dex')) if a.dex else [a.apk or Path('/sdcard/Download/微信8078.apk')]
assert inputs and all(path.is_file() for path in inputs), 'Complete host APK or DEX files required'
with tempfile.TemporaryDirectory(prefix='nice-floating-native-') as directory:
    out = Path(directory)
    (out / 'FloatingNativeContracts.java').write_text(code)
    (out / 'wanted.txt').write_text('\n'.join(methods))
    (out / 'fields.txt').write_text('\n'.join(fields))
    subprocess.run(['javac', '-cp', str(a.parser_jar), str(out / 'FloatingNativeContracts.java')], check=True)
    result = subprocess.run(['java', '-Xmx450m', '-cp', str(out) + ':' + str(a.parser_jar), 'FloatingNativeContracts',
                             str(out / 'wanted.txt'), str(out / 'fields.txt'), *map(str, inputs)],
                            check=True, text=True, capture_output=True, timeout=120)
    entries = []
    for line in result.stdout.splitlines():
        cells = line.split('\t')
        if cells[0] == 'METHOD':
            entries.append({'descriptor': cells[1], 'source': cells[2], 'flags': int(cells[3])})
        elif cells[0] == 'CLASS':
            entries.append({'class': cells[1], 'interfaces': cells[2].split(',') if cells[2] else [],
                            'fields': cells[3].split(',') if len(cells) > 3 and cells[3] else []})
        elif cells[0] == 'FIELD':
            entries.append({'field': cells[1], 'source': cells[2]})
        elif cells[0] == 'ACCESS':
            entries.append({'accessor': cells[1], 'verified_field': cells[2]})
    sources = []
    for path in inputs:
        with path.open('rb') as stream:
            sources.append({'name': path.name, 'sha256': hashlib.file_digest(stream, 'sha256').hexdigest()})
    report = {'scope': f'Complete local {a.profile} native contracts, panel state and color accessor bodies; no ART/rendering acceptance',
              'sources': sources, 'contracts': entries}
    if a.output:
        a.output.parent.mkdir(parents=True, exist_ok=True)
        a.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(f'PASS {a.profile}: {len(methods)} exact methods, {len(fields)} fields, panel state, color accessors and AppPanel writes; complete native input')
