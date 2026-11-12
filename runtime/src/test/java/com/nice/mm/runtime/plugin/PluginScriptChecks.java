package com.nice.mm.runtime.plugin;

import java.util.*;

/** Real interpreter in a JVM; Android isolated-process lifecycle is checked separately. */
public final class PluginScriptChecks {
    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args[0].equals("loop")) {
            new PluginScript("loop", "while(true) {}", text -> {});
            return;
        }
        List<String> output = new ArrayList<>();
        PluginScript script =
                new PluginScript(
                        "demo",
                        "int loads=0; void onLoad(){loads++;toast(\"loaded\"+loads);} void"
                            + " onHandleMsg(event){if(event.get(\"content\").equals(\"hello\"))toast(event.get(\"sender\"));}"
                            + " void onUnload(){toast(\"bye\");}",
                        output::add);
        script.callback("onHandleMsg", Map.of("content", "hello", "sender", "friend"));
        script.callback("onHostResume", Map.of("activity", "Page"));
        script.callback("onUnload", null);
        check(
                output.equals(List.of("loaded1", "friend", "bye")),
                "Callbacks and local state: " + output);
        new PluginScript("empty", "int count=1;", output::add);
        for (String source :
                List.of(
                        "System.exit(0);", "Runtime.getRuntime().exec(\"echo invalid\");",
                        "new java.lang.Thread().start();", "new java.io.File(\"/tmp\").list();",
                        "Class.forName(\"java.lang.System\");", "bridge.getClass();",
                        "bsh.Interpreter.mainSecurityGuard.remove(null);",
                                "this.interpreter.eval(\"1+1\");",
                        "new java.net.URL(\"https://invalid\");", "source(\"/tmp/script\");")) {
            boolean rejected = false;
            try {
                new PluginScript("denied", source, output::add);
            } catch (Exception expected) {
                rejected = true;
            }
            check(rejected, "Restricted API was accepted: " + source);
        }
        for (int i = 0; i < 20; i++) {
            PluginScript reopened =
                    new PluginScript("demo", "void onLoad(){toast(\"ok\");}", output::add);
            reopened.callback("onUnload", null);
        }
        System.out.println(
                "PASS real BeanShell load/unload/message/resume/missing callbacks, local state, 20"
                        + " reopen cycles, process/file/network/thread/reflection/internal-access"
                        + " denial");
    }

    static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
