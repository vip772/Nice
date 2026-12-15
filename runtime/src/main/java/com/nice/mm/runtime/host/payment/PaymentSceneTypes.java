package com.nice.mm.runtime.host.payment;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.json.JSONObject;

/** Reviewed 8.0.78/3180 and 8.0.80/3220 scene signatures from supplied DEX and decoded smali.
 * Metadata only: no global host references, Hook, constructor execution or DEX scan.
 */
public final class PaymentSceneTypes {
    public record Scene(Class<?> type, Constructor<?> constructor, Method completion) { }
    private final Scene receive;
    private final Scene unionReceive;
    private final Scene open;
    private final Scene unionOpen;
    public PaymentSceneTypes(long version, ClassLoader loader) throws ReflectiveOperationException {
        com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version); // Same signatures on both builds.
        receive = resolve(loader, "n6", int.class, int.class, String.class, String.class, int.class, String.class, String.class);
        unionReceive = resolve(loader, "o6", int.class, int.class, String.class, String.class, int.class, String.class);
        open = resolve(loader, "h6", int.class, int.class, String.class, String.class, String.class, String.class, String.class, String.class, String.class, String.class);
        unionOpen = resolve(loader, "i6", int.class, int.class, String.class, String.class, String.class, String.class, String.class, String.class, String.class, String.class);
    }
    private static Scene resolve(ClassLoader loader, String suffix, Class<?>... parameters) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.tencent.mm.plugin.luckymoney.model." + suffix, false, loader);
        Constructor<?> constructor = type.getDeclaredConstructor(parameters);
        Method completion = type.getDeclaredMethod("onGYNetEnd", int.class, String.class, JSONObject.class);
        if (completion.getReturnType() != void.class) throw new NoSuchMethodException("Payment completion signature");
        constructor.setAccessible(true);
        completion.setAccessible(true);
        return new Scene(type, constructor, completion);
    }
    public Scene receive() { return receive; }
    public Scene unionReceive() { return unionReceive; }
    public Scene open() { return open; }
    public Scene unionOpen() { return unionOpen; }
}
