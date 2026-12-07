package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Only the verified 3180 openwxhb completion, not arbitrary payment scenes. */
final class SharedRedPacketSceneTargets {
    static final int CAPACITY = 1;
    private SharedRedPacketSceneTargets() { }
    static boolean accepts(Executable executable, String owner) {
        if (!(owner.equals("auto_redpacket") || owner.equals("red_packet_details"))
                || !(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class || !method.getName().equals("onGYNetEnd")
                || !method.getDeclaringClass().getName().equals("com.tencent.mm.plugin.luckymoney.model.h6")) return false;
        Class<?>[] parameters = method.getParameterTypes();
        return parameters.length == 3 && parameters[0] == int.class && parameters[1] == String.class
                && parameters[2].getName().equals("org.json.JSONObject");
    }
    // Details writes only headTitle; claimant sees identical scene/JSON/other fields.
    static int order(Executable ignored, String owner) { return owner.equals("red_packet_details") ? 0 : 1; }
}
