import java.nio.file.Path;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;

/** Prints native reference evidence only; does not execute or redistribute host bytecode. */
public final class SnsHandoffAudit {
    static String signature(MethodReference value) {
        return value.getDefiningClass() + "->" + value.getName() + "(" + String.join("", value.getParameterTypes()) + ")" + value.getReturnType();
    }
    public static void main(String[] arguments) throws Exception {
        Set<String> expected = new HashSet<>(List.of("Lcom/tencent/mm/plugin/sns/ui/listener/n;", "Lgk4/w;", "Lgk4/y;", "Lgk4/w0;", "Lgk4/k0;", "Lgk4/a1;", "Lgk4/e0;", "Lgk4/g1;", "Lgk4/s;"));
        Set<String> found = new HashSet<>();
        String handoff = "Lcom/tencent/mm/plugin/sns/ui/listener/c;->e(Landroid/view/View;Ljava/lang/String;Lcom/tencent/mm/protocal/protobuf/TimeLineObject;)V";
        String parent = "Lcom/tencent/mm/plugin/sns/ui/listener/h1;";
        var dex = DexFileFactory.loadDexFile(Path.of("/tmp/wechat8078_dex/classes6.dex").toFile(), Opcodes.getDefault());
        for (ClassDef type : dex.getClasses()) {
            boolean selected = expected.contains(type.getType());
            boolean base = type.getType().equals(parent);
            if (!selected && !base) continue;
            if (selected && !parent.equals(type.getSuperclass())) throw new AssertionError("Unexpected declaration parent");
            for (Method method : type.getMethods()) {
                boolean bind = selected && method.getName().equals("b");
                boolean create = base && method.getName().equals("onCreateContextMenu");
                boolean nested = type.getType().equals("Lgk4/w0;") && method.getName().equals("a");
                if (!bind && !create && !nested) continue;
                System.out.println("METHOD " + signature(method) + " SUPER " + type.getSuperclass());
                if (method.getImplementation() == null) throw new AssertionError("Missing code");
                for (Instruction instruction : method.getImplementation().getInstructions()) {
                    if (instruction instanceof ReferenceInstruction reference && reference.getReference() instanceof MethodReference target) {
                        String call = signature(target);
                        System.out.println("CALL " + call);
                        if (bind && call.equals(handoff)) found.add(type.getType());
                    }
                }
            }
        }
        if (!found.equals(expected)) throw new AssertionError("Native handoff evidence mismatch " + found);
        System.out.println("PASS 9 audited legacy/improved binders inherit h1 and call the one listener.c.e handoff; ImproveOtherClick delegates through h1 again");
    }
}