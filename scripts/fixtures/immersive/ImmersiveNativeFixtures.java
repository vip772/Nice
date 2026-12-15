import java.nio.file.*;
import java.util.*;
import jdk.internal.org.objectweb.asm.*;
import org.json.*;

public class ImmersiveNativeFixtures implements Opcodes {
  static final Set<String> names =
      Set.of(
          "<init>",
          "onCreate",
          "onResume",
          "onDestroy",
          "onWindowFocusChanged",
          "q",
          "w",
          "setTo",
          "a",
          "c",
          "onPageSelected",
          "h",
          "C0",
          "B0",
          "A0",
          "y0",
          "Z0",
          "b1",
          "a1",
          "c1",
          "D",
          "k",
          "t",
          "z",
          "v",
          "onConfigurationChanged",
          "f",
          "d",
          "e",
          "g",
          "setVisibility",
          "onDraw",
          "y",
          "setImageDrawable",
          "setImageBitmap",
          "setStart2EndBgColorByActionBar",
          "setEnd2StartBgColorByNavigationBar",
          "setStart2EndBgColor",
          "setEnd2StartBgColor",
          "setBgColor",
          "onCreateView",
          "onViewCreated",
          "onActivityCreated",
          "getView",
          "onBindViewHolder",
          "dispatchChildAttached",
          "onAttachedToWindow",
          "onLayout",
          "setTabBackgroundColor",
          "setTabBackgroundResource",
          "setPanelBackgroundColor",
          "setEmojiPanelBackground",
          "setShowClose",
          "dispatchDraw",
          "closeChatting",
          "onMeasure",
          "getInstance",
          "getMainTabUI",
          "getLayoutView",
          "b",
          "m",
          "n",
          "dispatchTouchEvent",
          "u",
          "s",
          "onAnimationEnd",
          "setStart2EndBg",
          "setEnd2StartBg",
          "setBg",
          "setMStart2EndBg",
          "setMEnd2StartBg",
          "setMStart2EndBgByActionBar",
          "setMEnd2StartBgByNavigationBar");

  public static void main(String[] args) throws Exception {
    JSONArray items = new JSONArray(Files.readString(Path.of(args[0])));
    Path out = Path.of(args[1]);
    boolean desktopState = args.length > 2 && args[2].equals("--desktop-state");
    Set<String> defined = new HashSet<>(), dependencies = new HashSet<>();
    for (int i = 0; i < items.length(); i++)
      defined.add(Type.getType(items.getJSONObject(i).getString("class")).getInternalName());
    for (int i = 0; i < items.length(); i++) {
      JSONObject item = items.getJSONObject(i);
      String name = Type.getType(item.getString("class")).getInternalName();
      String parent = Type.getType(item.optString("super", "Ljava/lang/Object;")).getInternalName();
      dependencies.add(parent);
      ClassWriter writer = new ClassWriter(0);
      writer.visit(
          V17,
          ACC_PUBLIC | ACC_SUPER,
          name,
          null,
          parent,
          Set.of("com/tencent/mm/ui/v5", "com/tencent/mm/ui/t5").contains(name) ? new String[] {"java/lang/Runnable"} : null);
      JSONArray fields = item.getJSONArray("fields");
      for (int j = 0; j < fields.length(); j++) {
        JSONObject field = fields.getJSONObject(j);
        boolean desktopField = desktopState && name.equals("com/tencent/mm/plugin/taskbar/ui/b0")
            && Set.of("P", "x0", "I").contains(field.getString("name"));
        if (!desktopField && !Set.of("a", "c", "d", "f", "g", "m", "o", "v", "q", "u", "C", "T", "R", "G1", "K", "w", "x", "s", "X1", "W1", "U1", "T1", "itemView").contains(field.getString("name")))
          continue;
        String desc = field.getString("type");
        dep(Type.getType(desc), dependencies);
        writer
            .visitField(
                ACC_PUBLIC | (field.getInt("flags") & ACC_STATIC),
                field.getString("name"),
                desc,
                null,
                null)
            .visitEnd();
      }
      JSONArray methods = item.getJSONArray("methods");
      Set<String> emitted = new HashSet<>();
      for (int j = 0; j < methods.length(); j++) {
        JSONObject method = methods.getJSONObject(j);
        String m = method.getString("name"), desc = method.getString("signature");
        boolean desktopMethod = desktopState && name.equals("com/tencent/mm/plugin/taskbar/ui/b0")
            && Set.of("onScrollStateChanged", "k").contains(m);
        if (!desktopMethod && !names.contains(m)) continue;
        if (m.equals("<init>")
            && !Set.of(
                    "com/tencent/mm/ui/chatting/ChattingImageBGView",
                    "com/tencent/mm/ui/chatting/ChatFooterCustom",
                    "com/tencent/mm/plugin/taskbar/ui/b0",
                    "com/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView")
                .contains(name)) continue;
        if (!emitted.add(m + desc)) continue;
        for (Type type : Type.getArgumentTypes(desc)) dep(type, dependencies);
        Type ret = Type.getReturnType(desc);
        dep(ret, dependencies);
        int access = ACC_PUBLIC | (method.getInt("flags") & ACC_STATIC);
        MethodVisitor mv = writer.visitMethod(access, m, desc, null, null);
        mv.visitCode();
        if (m.equals("<init>")) {
          mv.visitVarInsn(ALOAD, 0);
          mv.visitMethodInsn(INVOKESPECIAL, parent, "<init>", "()V", false);
        }
        switch (ret.getSort()) {
          case Type.VOID:
            mv.visitInsn(RETURN);
            break;
          case Type.LONG:
            mv.visitInsn(LCONST_0);
            mv.visitInsn(LRETURN);
            break;
          case Type.FLOAT:
            mv.visitInsn(FCONST_0);
            mv.visitInsn(FRETURN);
            break;
          case Type.DOUBLE:
            mv.visitInsn(DCONST_0);
            mv.visitInsn(DRETURN);
            break;
          case Type.OBJECT:
          case Type.ARRAY:
            mv.visitInsn(ACONST_NULL);
            mv.visitInsn(ARETURN);
            break;
          default:
            mv.visitInsn(ICONST_0);
            mv.visitInsn(IRETURN);
        }
        int locals = (access & ACC_STATIC) == 0 ? 1 : 0;
        for (Type t : Type.getArgumentTypes(desc)) locals += t.getSize();
        mv.visitMaxs(4, locals);
        mv.visitEnd();
      }
      if (Set.of("com/tencent/mm/ui/v5", "com/tencent/mm/ui/t5").contains(name)) {
        MethodVisitor mv = writer.visitMethod(ACC_PUBLIC, "run", "()V", null, null);
        mv.visitCode();
        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 1);
        mv.visitEnd();
      }
      writer.visitEnd();
      write(out, name, writer.toByteArray());
    }
    int extras = 0;
    for (String name : dependencies) {
      if (defined.contains(name)) continue;
      try {
        Class.forName(
            name.replace('/', '.'), false, ImmersiveNativeFixtures.class.getClassLoader());
        continue;
      } catch (Throwable ignored) {
      }
      ClassWriter writer = new ClassWriter(0);
      writer.visit(V17, ACC_PUBLIC | ACC_SUPER, name, null, "java/lang/Object", null);
      writer.visitEnd();
      write(out, name, writer.toByteArray());
      extras++;
    }
    System.out.println(
        "Emitted retained native relevant declarations: "
            + defined.size()
            + ", descriptor-only doubles: "
            + extras);
  }

  static void dep(Type type, Set<String> deps) {
    if (type.getSort() == Type.ARRAY) dep(type.getElementType(), deps);
    else if (type.getSort() == Type.OBJECT) deps.add(type.getInternalName());
  }

  static void write(Path out, String name, byte[] bytes) throws Exception {
    Path p = out.resolve(name + ".class");
    Files.createDirectories(p.getParent());
    Files.write(p, bytes);
  }
}
