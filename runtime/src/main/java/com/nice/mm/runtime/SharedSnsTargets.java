package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** One physical SNS conversion/reply hook shared by the two fake-interaction owners. */
final class SharedSnsTargets {
    interface Installer { AutoCloseable install(Executable method, FeatureInterceptor callback) throws Exception; }
    private final SharedChatBindings shared;
    SharedSnsTargets(Installer installer, ResourceBudget handles, Consumer<Throwable> errors) {
        shared = new SharedChatBindings(installer::install, handles, errors,
                (method, owner) -> accepts(method, owner) || acceptsAfter(method, owner), 7);
    }
    static boolean owner(String f){return com.nice.mm.core.feature.SnsFakeSettings.owns(f);}
    static boolean accepts(Executable x,String f){
        if(!owner(f)||!(x instanceof Method m))return false;
        String n=m.getName(), c=m.getDeclaringClass().getName(); Class<?>[] p=m.getParameterTypes();
        if(c.equals("lm.t6") && n.equals("p0") && p.length==0 && m.getReturnType()==byte[].class && !Modifier.isStatic(m.getModifiers())) return true;
        if(c.equals("im.t6") && n.equals("p0") && p.length==0 && m.getReturnType()==byte[].class && !Modifier.isStatic(m.getModifiers())) return true;
        if(c.equals("com.tencent.mm.plugin.sns.storage.SnsInfo")&& !Modifier.isStatic(m.getModifiers()) && n.equals("convertFrom")&&p.length==1&&(p[0].equals(android.database.Cursor.class)||p[0].equals(android.content.ContentValues.class)))return true;
        if(c.equals("com.tencent.mm.plugin.sns.model.h6")&&Modifier.isStatic(m.getModifiers())) {
            List<String> parameters = Arrays.stream(p).map(Class::getName).toList();
            if (m.getReturnType().getName().equals("gd5.mg6")) {
                if (n.equals("o")) return parameters.equals(List.of("com.tencent.mm.plugin.sns.storage.SnsInfo",
                        "int", "java.lang.String", "long", "java.lang.String", "boolean", "int"));
                return (n.equals("n") || n.equals("r")) && parameters.equals(List.of(
                        "com.tencent.mm.plugin.sns.storage.SnsInfo", "int", "ek4.a", "gd5.mg6", "boolean", "int", "int"));
            }
            if (m.getReturnType().getName().equals("pc5.uf6")) {
                if (n.equals("m")) return parameters.equals(List.of("com.tencent.mm.plugin.sns.storage.SnsInfo",
                        "int", "java.lang.String", "long", "java.lang.String", "boolean", "int"));
                return (n.equals("o") || n.equals("r")) && parameters.equals(List.of(
                        "com.tencent.mm.plugin.sns.storage.SnsInfo", "int", "lj4.a", "pc5.uf6", "boolean", "int", "int"));
            }
            return false;
        }
        return false;
    }
    static boolean acceptsAfter(Executable x,String f){
        if (!owner(f) || !(x instanceof Method m) || !m.getDeclaringClass().getName().equals("com.tencent.mm.plugin.sns.storage.f2")) return false;
        return (m.getName().equals("x4") || m.getName().equals("l5"))
                && !Modifier.isStatic(m.getModifiers()) && m.getReturnType()==boolean.class
                && Arrays.stream(m.getParameterTypes()).map(Class::getName).toList().equals(
                        List.of("long", "com.tencent.mm.plugin.sns.storage.SnsInfo"));
    }
    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor action) throws Exception {
        return shared.subscribe(method, feature, action);
    }
    AutoCloseable subscribeAfter(Executable method, String feature, Consumer<FeatureInvocation> after) throws Exception {
        return shared.subscribe(method, feature, call -> {
            Object result = call.proceed();
            after.accept(new FeatureInvocation() {
                public Object receiver() { return call.receiver(); }
                public Object argument(int i) { return call.argument(i); }
                public int argumentCount() { return call.argumentCount(); }
                public Object result() { return result; }
                public void argument(int i, Object value) { throw new UnsupportedOperationException(); }
                public Object proceed() { throw new UnsupportedOperationException(); }
                public Object proceedWith(Object receiver, Object[] args) { throw new UnsupportedOperationException(); }
            });
            return result;
        });
    }
}
