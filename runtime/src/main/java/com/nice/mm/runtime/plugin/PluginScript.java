package com.nice.mm.runtime.plugin;

import bsh.Interpreter;
import bsh.security.SecurityGuard;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Only used in an OS isolated process. No host class loader or Android object enters the
 * interpreter.
 */
public final class PluginScript {
    private static boolean guardInstalled;

    private static synchronized void installGuard() {
        if (!guardInstalled) {
            Interpreter.mainSecurityGuard.add(new Guard());
            guardInstalled = true;
        }
    }

    private final Interpreter interpreter;
    private final Bridge bridge;

    public static final class Bridge {
        private final Consumer<String> toast;
        private int notices;

        public Bridge(Consumer<String> toast) {
            this.toast = toast;
        }

        public void toast(String text) {
            if (text == null || text.length() > 200 || ++notices > 4)
                throw new IllegalArgumentException("Plugin notice capacity");
            toast.accept(text);
        }

        void begin() {
            notices = 0;
        }
    }

    public PluginScript(String id, String source, Consumer<String> toast) throws Exception {
        bridge = new Bridge(toast);
        installGuard();
        bsh.Capabilities.setAccessibility(false);
        bridge.begin();
        PrintStream sink =
                new PrintStream(
                        new OutputStream() {
                            public void write(int ignored) {}
                        });
        interpreter = new Interpreter(new java.io.StringReader(""), sink, sink, false);
        interpreter.setClassLoader(PluginScript.class.getClassLoader());
        interpreter.set("pluginId", id);
        interpreter.set("bridge", bridge);
        interpreter.eval("void toast(String text) { bridge.toast(text); }");
        interpreter.eval(source);
        callback("onLoad", null);
    }

    public void callback(String name, Map<String, String> event) throws Exception {
        if (!Set.of("onLoad", "onUnload", "onHandleMsg", "onHostResume").contains(name))
            throw new IllegalArgumentException("Callback");
        bridge.begin();
        if (event == null) {
            if (interpreter.getNameSpace().getMethod(name, new Class<?>[0]) != null)
                interpreter.eval(name + "();");
        } else {
            // Local script data only; changes cannot reach the detached host snapshot.
            interpreter.set("__nice_event", new java.util.HashMap<>(event));
            try {
                if (interpreter.getNameSpace().getMethods().length > 128)
                    throw new IllegalStateException("Plugin method capacity");
                boolean present =
                        java.util.Arrays.stream(interpreter.getNameSpace().getMethods())
                                .anyMatch(method -> method.getName().equals(name));
                if (present) interpreter.eval(name + "(__nice_event);");
            } finally {
                interpreter.unset("__nice_event");
            }
        }
    }

    private static final class Guard implements SecurityGuard {
        private static final Set<String> STRING =
                Set.of(
                        "length",
                        "isEmpty",
                        "equals",
                        "equalsIgnoreCase",
                        "contains",
                        "startsWith",
                        "endsWith",
                        "substring",
                        "indexOf",
                        "lastIndexOf",
                        "trim",
                        "toLowerCase",
                        "toUpperCase",
                        "charAt",
                        "toString",
                        "replace");

        public boolean canInvokeStaticMethod(Class<?> type, String name, Object[] args) {
            return type == Math.class && !name.equals("random")
                    || type == String.class && name.equals("valueOf")
                    || (type == Integer.class
                                    || type == Long.class
                                    || type == Double.class
                                    || type == Boolean.class)
                            && Set.of(
                                            "parseInt",
                                            "parseLong",
                                            "parseDouble",
                                            "parseBoolean",
                                            "valueOf",
                                            "toString")
                                    .contains(name);
        }

        public boolean canConstruct(Class<?> type, Object[] args) {
            return type == String.class
                    || type == java.util.ArrayList.class
                    || type == java.util.HashMap.class;
        }

        public boolean canInvokeMethod(Object target, String name, Object[] args) {
            if (target instanceof Bridge) return name.equals("toast");
            if (target instanceof String) return STRING.contains(name);
            if (target instanceof Number || target instanceof Boolean)
                return Set.of("toString", "intValue", "longValue", "doubleValue", "equals")
                        .contains(name);
            if (target instanceof Map)
                return Set.of(
                                "get",
                                "getOrDefault",
                                "containsKey",
                                "size",
                                "isEmpty",
                                "put",
                                "remove",
                                "clear")
                        .contains(name);
            if (target instanceof java.util.List)
                return Set.of("get", "size", "isEmpty", "add", "remove", "clear").contains(name);
            return false;
        }

        public boolean canInvokeLocalMethod(String name, Object[] args) {
            return !Set.of(
                            "eval",
                            "source",
                            "exec",
                            "exit",
                            "print",
                            "println",
                            "load",
                            "save",
                            "setAccessibility",
                            "addClassPath",
                            "setClassPath",
                            "getClass",
                            "getClassPath",
                            "importCommands",
                            "javap",
                            "server",
                            "desktop",
                            "debug")
                    .contains(name);
        }

        public boolean canGetField(Object target, String field) {
            return target != null && target.getClass().isArray() && field.equals("length");
        }

        public boolean canGetStaticField(Class<?> type, String field) {
            return type == Math.class && Set.of("PI", "E").contains(field);
        }

        public boolean canSetField(Object target, String field, Object value) {
            return false;
        }

        public boolean canSetStaticField(Class<?> type, String field, Object value) {
            return false;
        }

        public boolean canExtends(Class<?> type) {
            return false;
        }

        public boolean canImplements(Class<?> type) {
            return false;
        }
    }
}
