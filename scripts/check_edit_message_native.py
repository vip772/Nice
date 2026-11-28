"""Check retained 3180 message storage bytecode, not Android/ART or chat data.

Read an existing APK, enumerate its DEX using JADX's migrated dexlib2, and
verify dirty-content/notification control flow. No host execution, network,
Gradle, APK build, real database, or modification of the APK is involved.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import re
import subprocess
import tempfile
import zipfile

JAVA = r'''
import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

public class EditMessageNativeChecks {
 static final String E="Lcom/tencent/mm/storage/e9;", F="Lcom/tencent/mm/storage/f9;";
 static final String B="Lim/c8;", S="Lqf5/s0;", V="Lqf5/v0;", N="Lvn3/l0;";
 static final Map<String,ClassDef> classes=new LinkedHashMap<>();
 static final Map<String,String> locations=new LinkedHashMap<>();
 static final Map<String,Method> methods=new LinkedHashMap<>();
 static final List<String> checks=new ArrayList<>();
 static final Set<String> targets=Set.of(E,F,B,S,V,N,"Ldx0/p3;","Lqf5/f0;");
 static class Body {
  final Method m; final List<Instruction> ins=new ArrayList<>(); final List<Integer> pc=new ArrayList<>();
  Body(String sig){m=methods.get(sig);require(m!=null,"Missing method "+sig);require(m.getImplementation()!=null,"No code "+sig);int p=0;for(Instruction i:m.getImplementation().getInstructions()){ins.add(i);pc.add(p);p+=i.getCodeUnits();}}
  int atRef(String ref){for(int i=0;i<ins.size();i++)if(ref(ins.get(i)).equals(ref))return i;throw new AssertionError("Missing reference "+ref+" in "+m);}
  int target(int i){return pc.get(i)+((OffsetInstruction)ins.get(i)).getCodeOffset();}
 }
 static void require(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 static void pass(String id,String text){checks.add("PASS\t"+id+"\t"+text);}
 static String ref(Instruction i){return i instanceof ReferenceInstruction?((ReferenceInstruction)i).getReference().toString():"";}
 static int reg(Instruction i){return ((OneRegisterInstruction)i).getRegisterA();}
 static int literal(Instruction i){return ((NarrowLiteralInstruction)i).getNarrowLiteral();}
 static String op(Instruction i){return i.getOpcode().name();}
 static String render(int pc,Instruction i){
  StringBuilder s=new StringBuilder(String.format("%04x  %s",pc,i.getOpcode().name));
  if(i instanceof FiveRegisterInstruction){FiveRegisterInstruction x=(FiveRegisterInstruction)i;int[] r={x.getRegisterC(),x.getRegisterD(),x.getRegisterE(),x.getRegisterF(),x.getRegisterG()};s.append(" {");for(int j=0;j<x.getRegisterCount();j++){if(j>0)s.append(',');s.append('v').append(r[j]);}s.append('}');}
  else if(i instanceof RegisterRangeInstruction){RegisterRangeInstruction x=(RegisterRangeInstruction)i;s.append(" {v").append(x.getStartRegister()).append(" .. v").append(x.getStartRegister()+x.getRegisterCount()-1).append('}');}
  else if(i instanceof ThreeRegisterInstruction){ThreeRegisterInstruction x=(ThreeRegisterInstruction)i;s.append(" v").append(x.getRegisterA()).append(",v").append(x.getRegisterB()).append(",v").append(x.getRegisterC());}
  else if(i instanceof TwoRegisterInstruction){TwoRegisterInstruction x=(TwoRegisterInstruction)i;s.append(" v").append(x.getRegisterA()).append(",v").append(x.getRegisterB());}
  else if(i instanceof OneRegisterInstruction)s.append(" v").append(reg(i));
  if(i instanceof WideLiteralInstruction)s.append(" #").append(((WideLiteralInstruction)i).getWideLiteral());
  if(i instanceof ReferenceInstruction){
    Reference reference=((ReferenceInstruction)i).getReference();
    s.append(' ');
    if(reference instanceof StringReference){
     String value=((StringReference)reference).getString();
     s.append('"').append(value.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t")).append('"');
    } else s.append(reference);
   }
  if(i instanceof OffsetInstruction)s.append(" -> ").append(String.format("%04x",pc+((OffsetInstruction)i).getCodeOffset()));
  return s.toString();
 }
 static void snippet(PrintWriter w,String signature,int from,int to){
  Body b=new Body(signature);int start=from<0?Math.max(0,b.ins.size()+from):from;int end=to<0?b.ins.size():Math.min(to,b.ins.size());
  w.println("\nMETHOD "+signature+" flags="+b.m.getAccessFlags()+" registers="+b.m.getImplementation().getRegisterCount()+" totalInstructions="+b.ins.size());
  if(start>0)w.println("... preceding instructions omitted ...");for(int i=start;i<end;i++)w.println(render(b.pc.get(i),b.ins.get(i)));if(end<b.ins.size())w.println("... following instructions omitted ...");
 }
 public static void main(String[] args)throws Exception{
  Path out=Path.of(args[0]);
  for(int f=1;f<args.length;f++)for(ClassDef c:DexFileFactory.loadDexFile(new File(args[f]),Opcodes.getDefault()).getClasses())if(targets.contains(c.getType())){
   require(!classes.containsKey(c.getType()),"Duplicate class "+c.getType());classes.put(c.getType(),c);locations.put(c.getType(),Path.of(args[f]).getFileName().toString());for(Method m:c.getMethods())methods.put(m.toString(),m);
  }
  require(classes.keySet().equals(targets),"Incomplete target classes "+classes.keySet());
  require(classes.get(E).getSuperclass().equals("Ldx0/p3;")&&classes.get("Ldx0/p3;").getSuperclass().equals(B)&&classes.get(B).getSuperclass().equals("Lqf5/f0;")&&classes.get(F).getSuperclass().equals(S),"Storage/message ancestry changed");
  pass("ancestry","e9 -> dx0.p3 -> im.c8 -> qf5.f0; f9 -> qf5.s0");
  String ctor=E+"-><init>()V", baseCtor=B+"-><init>()V", from=E+"->convertFrom(Landroid/database/Cursor;)V";
  String baseFrom=B+"->convertFrom(Landroid/database/Cursor;)V", setter=E+"->b1(Ljava/lang/String;)V", baseSetter=B+"->b1(Ljava/lang/String;)V";
  String to=E+"->convertTo()Landroid/content/ContentValues;", baseTo=B+"->convertTo()Landroid/content/ContentValues;";
  String ic=F+"->Ic(J"+E+")I", qc=F+"->Qc(J"+E+"Z)I", notify=S+"->doNotify()V", publish=F+"->Z0("+N+")V";
  String event=N+"-><init>(Ljava/lang/String;Ljava/lang/String;"+E+"I)V", flush=V+"->c()V";
  Body nativeCtor=new Body(ctor);
  require((nativeCtor.m.getAccessFlags()&1)!=0,"e9 constructor no longer public");
  nativeCtor.atRef("Ldx0/p3;-><init>()V");
  new Body("Ldx0/p3;-><init>()V").atRef(baseCtor);
  Body s=new Body(baseSetter);require(s.ins.size()==4,"Base setter changed");
  require(op(s.ins.get(0)).equals("IPUT_OBJECT")&&ref(s.ins.get(0)).equals(B+"->field_content:Ljava/lang/String;"),"Setter must assign field_content");
  require(op(s.ins.get(1)).equals("CONST_4")&&literal(s.ins.get(1))==1,"Setter dirty literal must be true");
  require(op(s.ins.get(2)).equals("IPUT_BOOLEAN")&&ref(s.ins.get(2)).equals(B+"->o:Z")&&reg(s.ins.get(1))==reg(s.ins.get(2)),"Setter must set content dirty flag");
  require(reg(s.ins.get(0))==s.m.getImplementation().getRegisterCount()-1&&op(s.ins.get(3)).equals("RETURN_VOID"),"Setter must use input content");
  Body es=new Body(setter);require(es.atRef(baseSetter)==es.ins.size()-2&&op(es.ins.get(es.ins.size()-2)).equals("INVOKE_SUPER"),"e9 setter must finish with dirty-aware super setter");
  pass("content-setter-dirty","im.c8.b1 writes field_content then o=true; e9.b1 ends in invoke-super");
  Body ct=new Body(baseCtor);int dirtyInit=ct.atRef(B+"->o:Z");boolean zero=false;int dirtyReg=reg(ct.ins.get(dirtyInit));for(int i=0;i<dirtyInit;i++)if(ct.ins.get(i) instanceof NarrowLiteralInstruction&&reg(ct.ins.get(i))==dirtyReg)zero=literal(ct.ins.get(i))==0;require(zero,"New message must start with content dirty=false");
  pass("fresh-constructor","new e9 calls parent constructors; im.c8 content dirty starts false, not a reused UI message");
  Body cv=new Body(baseTo);int gate=cv.atRef(B+"->o:Z");require(op(cv.ins.get(gate)).equals("IGET_BOOLEAN"),"convertTo must read dirty flag");
  require(op(cv.ins.get(gate+1)).equals("IF_EQZ")&&reg(cv.ins.get(gate))==reg(cv.ins.get(gate+1)),"convertTo must skip content on false dirty");
  require(ref(cv.ins.get(gate+2)).equals("content")&&ref(cv.ins.get(gate+3)).equals(B+"->field_content:Ljava/lang/String;")&&ref(cv.ins.get(gate+4)).equals("Landroid/content/ContentValues;->put(Ljava/lang/String;Ljava/lang/String;)V")&&cv.target(gate+1)>cv.pc.get(gate+4),"convertTo content put must be dominated by dirty guard");
  require(new Body(to).atRef(baseTo)>=0,"e9.convertTo must delegate");
  pass("convertTo-dirty-condition","o==false branches beyond ContentValues.put(content); direct field assignment alone is not persisted");
  Body fr=new Body(from);require(fr.atRef(baseFrom)==0&&op(fr.ins.get(0)).equals("INVOKE_SUPER"),"e9.convertFrom must use real parent cursor decoder");
  Body bf=new Body(baseFrom);bf.atRef("Landroid/database/Cursor;->getString(I)Ljava/lang/String;");bf.atRef(B+"->field_content:Ljava/lang/String;");bf.atRef(B+"->parseBuff()V");
  require(fr.ins.stream().anyMatch(i->i instanceof WideLiteralInstruction&&((WideLiteralInstruction)i).getWideLiteral()==2097152),"Large message threshold changed; review decoder side effects");
  pass("fresh-full-cursor-decoder","e9.convertFrom(Cursor) delegates to full column decoder and parseBuff; >2Mi char native repair branch exists, so reject content before calling");
  Body i=new Body(ic);require(i.ins.size()==4&&op(i.ins.get(0)).equals("CONST_4")&&literal(i.ins.get(0))==1&&ref(i.ins.get(1)).equals(qc)&&op(i.ins.get(2)).equals("MOVE_RESULT")&&op(i.ins.get(3)).equals("RETURN"),"Ic must delegate to Qc with notify=true");
  require(((FiveRegisterInstruction)i.ins.get(1)).getRegisterG()==reg(i.ins.get(0)),"Ic notify argument changed");
  pass("Ic-delegation","Ic(long,e9) invokes Qc(long,e9,true) and returns result");
  Body q=new Body(qc);int qn=q.atRef(notify),qz=q.atRef(publish),qe=q.atRef(event);require(qn<qe&&qe<qz,"Native notification order changed");
  require(op(q.ins.get(qn-2)).equals("IF_EQZ")&&op(q.ins.get(qn-1)).equals("IF_EQZ")&&q.target(qn-2)>q.pc.get(qz)&&q.target(qn-1)>q.pc.get(qz),"Qc must guard notification by nonzero update result and notify flag");
  require(reg(q.ins.get(qn-2))==q.m.getImplementation().getRegisterCount()-4&&reg(q.ins.get(qn-1))==q.m.getImplementation().getRegisterCount()-1,"Qc result/notify guard registers changed");
  q.atRef(to);q.atRef("Lqf5/k0;->q(Ljava/lang/String;Landroid/content/ContentValues;Ljava/lang/String;[Ljava/lang/String;)I");q.atRef("Ldx0/b3;->u1(Lqf5/k0;Ljava/lang/String;Loy5/w;[Lcom/tencent/wcdb/orm/Field;J)Z");
  require(q.ins.stream().anyMatch(x->ref(x).equals("update")),"Native event must be update");
  pass("Qc-notification-guards","both DB backends serialize convertTo; result != 0 AND notify precede doNotify then update event then Z0");
  Body nt=new Body(notify);nt.atRef("*");nt.atRef("Lqf5/w0;-><init>(Ljava/lang/String;)V");require(nt.atRef(V+"->d(Ljava/lang/Object;)Z")<nt.atRef(flush),"doNotify queue/flush order changed");
  Body z=new Body(publish);int enqueue=z.atRef(V+"->d(Ljava/lang/Object;)Z"),zf=z.atRef(flush);require(enqueue<zf&&op(z.ins.get(zf-1)).equals("IF_EQZ")&&z.target(zf-1)>z.pc.get(zf),"Z0 must flush only newly enqueued event");
  pass("notify-publication","doNotify emits wildcard default notification; Z0 enqueues vn3.l0 and flushes only on new event");
  Body ev=new Body(event);ev.atRef(N+"->a:Ljava/lang/String;");ev.atRef(N+"->b:Ljava/lang/String;");ev.atRef(N+"->d:I");ev.atRef("Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z");ev.atRef(E+"->l0()J");
  pass("update-event-payload","vn3.l0(talker,action,e9,int) carries the full message in c:ArrayList and its sequence");
  Body fl=new Body(flush);fl.atRef(V+"->a:I");int flushCall=fl.atRef(V+"->e()V");require(op(fl.ins.get(flushCall-1)).equals("IF_NEZ")&&fl.target(flushCall-1)>fl.pc.get(flushCall),"Native notify lock gate changed");
  pass("native-lock-gate","v0.c preserves native notification lock; do not force unlock or promise synchronous pixel delivery");
  try(PrintWriter w=new PrintWriter(Files.newBufferedWriter(out.resolve("native-contracts.tsv")))){for(String c:classes.keySet())w.println("CLASS\t"+c+"\t"+locations.get(c)+"\t"+classes.get(c).getSuperclass());for(String row:checks)w.println(row);}
  try(PrintWriter w=new PrintWriter(Files.newBufferedWriter(out.resolve("method-fragments.txt")))){
   w.println("Real DEX instructions via com.android.tools.smali.dexlib2; offsets are code units, v registers are absolute. Only labeled sections are abbreviated; not host execution.");
   snippet(w,baseSetter,0,-1);
   snippet(w,setter,-3,-1);
   snippet(w,ctor,0,-1);
   snippet(w,"Ldx0/p3;-><init>()V",0,-1);
   snippet(w,baseCtor,0,26);
   snippet(w,baseTo,gate-3,gate+7);
   snippet(w,to,0,-1);
   snippet(w,from,0,12);
   int contentRead=bf.atRef(B+"->field_content:Ljava/lang/String;");
   snippet(w,baseFrom,contentRead-4,contentRead+3);
   snippet(w,baseFrom,-8,-1);
   for(int x=0;x<fr.ins.size();x++)if(fr.ins.get(x) instanceof WideLiteralInstruction&&((WideLiteralInstruction)fr.ins.get(x)).getWideLiteral()==2097152)snippet(w,from,Math.max(0,x-5),x+6);
   snippet(w,ic,0,-1);
   snippet(w,qc,0,-1);
   snippet(w,notify,0,-1);
   snippet(w,publish,0,-1);
   snippet(w,event,0,-1);
   snippet(w,flush,0,-1);
  }
  for(String row:checks)System.out.println(row);System.out.println("PASS static contracts only; no ART, pixels, message content, or real database was executed");
 }
}
'''


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as handle:
        for block in iter(lambda: handle.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def jadx_library(path):
    candidates = [path] if path.is_file() else sorted((path / 'lib').glob('*.jar')) + sorted(path.glob('*.jar'))
    for candidate in candidates:
        with zipfile.ZipFile(candidate) as archive:
            if 'com/android/tools/smali/dexlib2/DexFileFactory.class' in archive.namelist():
                return candidate.resolve()
    raise ValueError('JADX fat jar with migrated com.android.tools.smali.dexlib2 is required')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, required=True, help='Existing original WeChat 3180 APK, read-only')
    parser.add_argument('--jadx', type=Path, required=True, help='JADX installation, lib directory, or fat jar')
    parser.add_argument('--report-dir', type=Path, required=True)
    args = parser.parse_args()
    apk, report_dir = args.apk.resolve(), args.report_dir.resolve()
    library = jadx_library(args.jadx.resolve())
    before = (apk.stat().st_size, apk.stat().st_mtime_ns, sha256(apk))
    script_hash = sha256(Path(__file__))
    report_dir.mkdir(parents=True, exist_ok=True)
    result = {
        'status': 'failed', 'scope': '3180 native DEX static contracts, not ART or device UI',
        'apk': {'name': apk.name, 'bytes': before[0], 'sha256': before[2]},
        'tool': {'jar': library.name, 'sha256': sha256(library),
                 'api': 'com.android.tools.smali.dexlib2.DexFileFactory.loadDexFile',
                 'javaSourceSha256': hashlib.sha256(JAVA.encode()).hexdigest()},
        'checkerSha256': script_hash, 'dex': [], 'contracts': [],
        'boundaries': [
            'No Android/ART, live application, real chat database, network, Gradle or APK build.',
            'Fresh decoding requires a new e9 and the complete row; check content capacity before convertFrom.',
            'The native >2Mi-character repair branch is not executed; callers must enforce the smaller 512Ki limit before decoding.',
            'Notify publication may be deferred by native locks and listener Loopers; pixels remain device acceptance.',
            'Keep content CAS; native Ic is a second non-CAS write and must not be replayed after CAS.',
        ],
    }
    logs = []
    code = 1
    try:
        with tempfile.TemporaryDirectory(prefix='nice-edit-native-134-') as directory:
            work = Path(directory)
            dex_paths = []
            with zipfile.ZipFile(apk) as archive:
                names = [n for n in archive.namelist() if re.fullmatch(r'classes(?:[2-9]|1[0-9])?\.dex', n)]
                expected = ['classes.dex', *[f'classes{i}.dex' for i in range(2, 18)]]
                if len(names) != 17 or set(names) != set(expected):
                    raise ValueError('Expected exactly classes.dex and classes2..17.dex for the retained 3180 APK')
                for name in expected:
                    data = archive.read(name)
                    target = work / name
                    target.write_bytes(data)
                    dex_paths.append(target)
                    result['dex'].append({'entry': name, 'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest()})
            source = work / 'EditMessageNativeChecks.java'
            source.write_text(JAVA)
            commands = [
                ['javac', '--release', '17', '-cp', str(library), str(source)],
                ['java', '-Xmx450m', '-cp', os.pathsep.join([str(work), str(library)]),
                 'EditMessageNativeChecks', str(report_dir), *map(str, dex_paths)],
            ]
            for command in commands:
                completed = subprocess.run(command, text=True, capture_output=True, timeout=180)
                logs.append(f'{Path(command[0]).name}: exit={completed.returncode}\n' + completed.stdout + completed.stderr)
                if completed.returncode:
                    raise RuntimeError(f'{Path(command[0]).name} failed with exit {completed.returncode}')
            rows = (report_dir / 'native-contracts.tsv').read_text().splitlines()
            result['classes'] = [dict(zip(('type', 'dex', 'superclass'), row.split('\t')[1:])) for row in rows if row.startswith('CLASS\t')]
            result['contracts'] = [dict(zip(('id', 'evidence'), row.split('\t')[1:])) for row in rows if row.startswith('PASS\t')]
            after = (apk.stat().st_size, apk.stat().st_mtime_ns, sha256(apk))
            if after != before or sha256(Path(__file__)) != script_hash:
                raise RuntimeError('APK or checker changed during validation')
            result['status'] = 'passed'
            result['apkUnchanged'] = True
            result['checkCount'] = len(result['contracts'])
            code = 0
    except Exception as failure:
        result['failure'] = f'{type(failure).__name__}: {failure}'
        logs.append(result['failure'])
    (report_dir / 'native-check.log').write_text('\n'.join(logs).rstrip() + '\n')
    (report_dir / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    print(f"{'PASS' if code == 0 else 'FAIL'} edit-message native contracts: {len(result['contracts'])}; report: {report_dir}")
    return code


if __name__ == '__main__':
    raise SystemExit(main())
