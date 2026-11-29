"""Execute persisted member-name fallback, including malformed and misaligned data."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixture = r'''
import com.nice.mm.runtime.host.RoomMemberNames;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
public class RoomChecks {
    static byte[] field(int tag, byte[] value) {
        var out = new ByteArrayOutputStream(); out.write(tag); out.write(value.length);
        out.writeBytes(value); return out.toByteArray();
    }
    static byte[] entry(String id, String name) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(field(10,id.getBytes(StandardCharsets.UTF_8)));
        out.writeBytes(field(18,name.getBytes(StandardCharsets.UTF_8)));
        return field(10,out.toByteArray());
    }
    static void check(String expected, byte[] data, String members, String names, String member) {
        String result = RoomMemberNames.resolve(data,members,names,member);
        if (!expected.equals(result)) throw new AssertionError(expected+" != "+result);
    }
    static String reference(String members,String names,String member) {
        if(members.isEmpty()||names.isEmpty())return "";
        String[] ids=members.split(";");
        for(String delimiter:new String[]{"\u0001","\u0002","\n",";"}) {
            String[] values=names.split(java.util.regex.Pattern.quote(delimiter),-1);
            if(values.length!=ids.length)continue;
            for(int i=0;i<ids.length;i++)if(member.equals(ids[i])) {
                String value=values[i].trim();return value.equals(member)?"":value;
            }
            return "";
        }
        return "";
    }
    public static void main(String[] args) {
        if(args.length>0) {
            String ids="a;".repeat(131072),names="b;".repeat(131071)+"b";
            check("",null,ids,names,"absent");
            check("b",null,ids,names,"a");
            check("b",new byte[]{10,(byte)255},ids,names,"a");
            System.out.println("PASS: 256Ki-char separator-dense room fallback with 12MiB heap; bounded live allocations, not ART/RAM evidence");
            return;
        }
        var random=new java.util.Random(3180);
        String[] tokens={"","alice","bob"," 甲 ","乙","\uD83D\uDE00"};
        char[] delimiters={'\u0001','\u0002','\n',';'};
        for(int sample=0;sample<2000;sample++) {
            var ids=new StringBuilder();var names=new StringBuilder();
            int count=1+random.nextInt(8);char delimiter=delimiters[random.nextInt(4)];
            for(int i=0;i<count;i++) {
                if(i>0){ids.append(';');names.append(delimiter);}
                ids.append(tokens[random.nextInt(tokens.length)]);
                names.append(tokens[random.nextInt(tokens.length)]);
            }
            if(random.nextBoolean())ids.append(';');
            String target=tokens[random.nextInt(tokens.length)];
            check(reference(ids.toString(),names.toString(),target),null,ids.toString(),names.toString(),target);
        }
        check("群昵称",entry("bob","群昵称"),"alice;bob","甲;乙","bob");
        check("乙",null,"alice;bob","甲;乙","bob");
        check("乙",null,"alice;bob","甲\u0001乙","bob");
        check("乙",null,"alice;bob","甲\u0002乙","bob");
        check("乙",null,"alice;bob","甲\n乙","bob");
        check("",null,"alice;bob","无法对齐","bob");
        check("",null,"alice;bob","甲;bob","bob");
        check("乙",new byte[]{10,100,1},"alice;bob","甲;乙","bob");
        check("",entry("bob","bob"),"alice;bob","甲;乙","bob");
        check("",entry("alice","甲"),"alice;bob","甲;","bob");
        var out = new ByteArrayOutputStream();out.writeBytes(entry("bob","群昵称"));out.writeBytes(new byte[]{10,100});
        check("群昵称",out.toByteArray(),"alice;bob","甲;乙","bob");
        boolean rejected=false;
        try { RoomMemberNames.resolve(new byte[262145],"","","bob"); }
        catch (IllegalArgumentException expected) { rejected=true; }
        if(!rejected) throw new AssertionError("roomdata capacity");
        rejected=false;
        try { RoomMemberNames.resolve(null,"bob","x".repeat(4097),"bob"); }
        catch (IllegalArgumentException expected) { rejected=true; }
        if(!rejected) throw new AssertionError("name capacity");
        System.out.println("PASS: production roomdata precedence, four delimiters, mismatch, identity, corrupt/truncated tail, capacities");
    }
}
'''
with tempfile.TemporaryDirectory(prefix='nice-room-names-') as tmp:
    test = Path(tmp) / 'RoomChecks.java'
    test.write_text(fixture)
    subprocess.run(['javac','--release','17','-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/host/RoomMemberNames.java'),str(test)],check=True)
    subprocess.run(['java','-cp',tmp,'RoomChecks'],check=True,timeout=15)
    subprocess.run(['java','-Xmx12m','-cp',tmp,'RoomChecks','dense'],check=True,timeout=15)
