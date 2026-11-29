package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Model native API102 dispatch, never a substitute for a production installer or shared manager. */
public final class NotificationJvmBridge {
    public static final Map<Executable,XposedInterface.Hooker> hooks = new ConcurrentHashMap<>();
    public static final Map<Long,com.tencent.mm.storage.e9> messages = new ConcurrentHashMap<>();
    public static final AtomicInteger nativeCalls = new AtomicInteger();
    public static int attempts, failAt = -1;
    public static Executable failUnhook;
    public interface Body { Object run(Object[] arguments) throws Throwable; }
    public static Object field(Object value,String name) throws Exception {
        for(Class<?> c=value.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(value);}catch(NoSuchFieldException absent){}
        throw new NoSuchFieldException(name);
    }
    public static long budget(RuntimeServices services,String name) throws Exception {return ((ResourceBudget)field(services,name)).used();}
    public static Object owned(FeatureContext feature,Class<?> type) throws Exception {
        Object scope=field(field(feature,"session"),"resources");
        for(Object value:(Collection<?>)field(scope,"resources")) {
            if(type.isInstance(value))return value;
            for(Field f:value.getClass().getDeclaredFields())if(!Modifier.isStatic(f.getModifiers())){f.setAccessible(true);Object nested=f.get(value);if(type.isInstance(nested))return nested;}
        }
        throw new AssertionError("Real production resource missing: "+type);
    }
    public static XposedInterface api() {
        return (XposedInterface)Proxy.newProxyInstance(NotificationJvmBridge.class.getClassLoader(),new Class[]{XposedInterface.class},(p,m,args)->{
            if(m.getName().equals("getModuleApplicationInfo"))return new android.content.pm.ApplicationInfo();
            if(!m.getName().equals("hook"))throw new AssertionError(m);
            Executable target=(Executable)args[0];
            return Proxy.newProxyInstance(NotificationJvmBridge.class.getClassLoader(),new Class[]{XposedInterface.HookBuilder.class},(b,event,values)->{
                if(!event.getName().equals("intercept"))return b;
                if(++attempts==failAt)throw new IllegalStateException("fixture physical installation refusal "+attempts);
                if(hooks.putIfAbsent(target,(XposedInterface.Hooker)values[0])!=null)throw new AssertionError("Duplicate physical hook "+target);
                return Proxy.newProxyInstance(NotificationJvmBridge.class.getClassLoader(),new Class[]{XposedInterface.HookHandle.class},(h,operation,unused)->{
                    if(operation.getName().equals("unhook")){if(target.equals(failUnhook))throw new IllegalStateException("fixture unhook refusal");hooks.remove(target);}
                    return operation.getName().equals("getExecutable")?target:null;
                });
            });
        });
    }
    public static Object invoke(Executable target,Object receiver,Object[] arguments,Body body) throws Throwable {
        var callback=hooks.get(target);AtomicInteger count=new AtomicInteger();
        XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(NotificationJvmBridge.class.getClassLoader(),new Class[]{XposedInterface.Chain.class},(p,m,values)->switch(m.getName()){
            case "getThisObject" -> receiver;
            case "getArgs" -> Arrays.asList(arguments);
            case "proceed","proceedWith" -> {
                if(count.incrementAndGet()>1)throw new AssertionError("Host called twice: "+target);
                Object[] actual=arguments;if(values!=null)for(Object v:values)if(v instanceof Object[] a)actual=a;
                nativeCalls.incrementAndGet();yield body.run(actual);
            }
            default -> throw new AssertionError(m);
        });
        if(callback!=null)return callback.intercept(chain);
        nativeCalls.incrementAndGet();return body.run(arguments);
    }
    public static Object call(Object receiver,String name,Class<?>[] types,Object[] arguments,Body body){
        try{return invoke(receiver.getClass().getDeclaredMethod(name,types),receiver,arguments,body);}
        catch(Throwable t){return NotificationJvmBridge.<RuntimeException>raise(t);}
    }
    private static <E extends Throwable> Object raise(Throwable failure)throws E{throw(E)failure;}
}
