package bsh;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

/** Real interpreter selection behavior plus observable disabled-debug work. */
public final class ReflectBehaviorChecks {
    private static int rendered;
    public static final class RenderProbe extends BshMethod {
        RenderProbe() { super("probe", new Class<?>[] {String.class}, args -> args[0]); }
        @Override public String toString() { rendered++; return "probe"; }
    }
    public static final class Target {
        public String getValue() { return "property"; }
        public String pick(String value) { return "string"; }
        public String pick(Object value) { return "object"; }
        public String join(String... values) { return String.join(":", values); }
    }
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        boolean optimized = args.length == 0 || !args[0].equals("baseline");
        PrintStream previous = Interpreter.Console.debug;
        ByteArrayOutputStream trace = new ByteArrayOutputStream();
        PrintStream capture = new PrintStream(trace);
        Interpreter.Console.debug = capture;
        try {
            Capabilities.setAccessibility(false);
            for (boolean debug : new boolean[] {false, true}) {
                Interpreter.DEBUG.set(debug);
                Interpreter interpreter = new Interpreter(new java.io.StringReader(""), capture, capture, false);
                interpreter.set("target", new Target());
                interpreter.eval("String select(String s){return \"string\";} "
                        + "String select(Object o){return \"object\";} "
                        + "String gather(String... parts){return String.join(\":\",parts);} "
                        + "String String.niceMarker(){return \"extension\";}");
                check("string".equals(interpreter.eval("select(\"x\");")));
                check("object".equals(interpreter.eval("select(new Object());")));
                check("a:b".equals(interpreter.eval("gather(\"a\",\"b\");")));
                check("extension".equals(interpreter.eval("\"x\".niceMarker();")));
                check("string".equals(interpreter.eval("target.pick(\"x\");")));
                check("a:b".equals(interpreter.eval("target.join(\"a\",\"b\");")));
                check("property".equals(interpreter.eval("target.value;")));
                check("ok".equals(interpreter.eval("new String(\"ok\");")));
                check(Integer.valueOf(7).equals(Primitive.unwrap(interpreter.eval("Math.max(3,7);"))));
            }
            Interpreter.DEBUG.set(false);
            rendered = 0;
            BshMethod probe = new RenderProbe();
            check(Reflect.findMostSpecificBshMethodIndex(new Class<?>[] {String.class}, List.of(probe)) == 0);
            check(rendered == (optimized ? 0 : 1));
            Interpreter.DEBUG.set(true);
            check(Reflect.findMostSpecificBshMethodIndex(new Class<?>[] {String.class}, List.of(probe)) == 0);
            check(rendered == (optimized ? 1 : 2));
            check(trace.toString().contains("probe"));
            System.out.println("PASS " + (optimized ? "current" : "baseline")
                    + " real BeanShell overload/varargs/extension/Java methods/property/constructor/static call; debug output retained; disabled-debug candidate rendering="
                    + (optimized ? 0 : 1));
        } finally {
            Interpreter.DEBUG.remove();
            Interpreter.Console.debug = previous;
        }
    }
}
