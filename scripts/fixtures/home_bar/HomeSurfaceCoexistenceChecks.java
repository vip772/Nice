package com.nice.mm.runtime;

import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;

/** Exact native contracts through production managers; adapter/Android bodies are JVM doubles. */
public final class HomeSurfaceCoexistenceChecks {
    private static final String COLOR = "home_text_color", IMMERSIVE = "four_page_immersive";
    private static final Map<Executable,XposedInterface.Hooker> hooks = new HashMap<>();
    private static boolean failUnhook;
    private static void check(boolean v, String s) { if (!v) throw new AssertionError(s); }
    private static Object proxy(Class<?> t, java.lang.reflect.InvocationHandler h) {
        return Proxy.newProxyInstance(t.getClassLoader(),new Class<?>[]{t},h);
    }
    private static XposedInterface api() {
        return (XposedInterface)proxy(XposedInterface.class,(self,m,a)-> {
            if (!m.getName().equals("hook")) throw new AssertionError(m);
            Executable target=(Executable)a[0];
            return proxy(XposedInterface.HookBuilder.class,(b,n,v)-> {
                if (!n.getName().equals("intercept")) return b;
                check(hooks.putIfAbsent(target,(XposedInterface.Hooker)v[0])==null,"one physical hook");
                return proxy(XposedInterface.HookHandle.class,(h,c,z)-> {
                    if(c.getName().equals("unhook")) {
                        if(failUnhook) {failUnhook=false;throw new IllegalStateException("unhook fixture");}
                        hooks.remove(target);
                    }
                    return c.getName().equals("getExecutable")?target:null;
                });
            });
        });
    }
    private static long used(RuntimeServices s,String field,String owner)throws Exception {
        var f=RuntimeServices.class.getDeclaredField(field);f.setAccessible(true);
        return ((ResourceBudget)f.get(s)).used(owner);
    }
    private static View invoke(Method target,Object receiver,View row,List<String> events,boolean fail)throws Throwable {
        int[] calls={0};
        List<Object> args=Arrays.asList(3,row,null);
        var chain=(XposedInterface.Chain)proxy(XposedInterface.Chain.class,(self,m,a)->switch(m.getName()) {
            case "getThisObject" -> receiver;
            case "getArgs" -> args;
            case "proceed", "proceedWith" -> {
                check(++calls[0]==1,"single native execution");events.add("host");
                if(fail)throw new IllegalArgumentException("host fixture");
                yield row;
            }
            default -> throw new AssertionError(m);
        });
        View result=(View)hooks.get(target).intercept(chain);
        check(calls[0]==1 && result==row,"result identity and single host call");return result;
    }
    private static AutoCloseable subscribe(RuntimeServices s,Method target,String owner,List<String> events)throws Exception {
        if(owner.equals(COLOR))return s.modify(target,owner,call->{
            check((int)call.argument(0)==3,"original binding args");events.add("color-before");
            Object result=call.proceed();events.add("color-after");return result;
        });
        return s.after(target,owner,call->{check(call.result()==call.argument(1),"observation result identity");events.add("immersive-after");});
    }
    public static void main(String[] ignored)throws Throwable {
        for(String name:List.of("com.tencent.mm.ui.contact.e","com.tencent.mm.ui.base.preference.g0")) {
            Class<?> type=Class.forName(name);
            Method target=type.getDeclaredMethod("getView",int.class,View.class,ViewGroup.class);
            Method other=type.getDeclaredMethod("getView",long.class,View.class,ViewGroup.class);
            check(SharedHomeSurfaceTargets.acceptsAfter(target,IMMERSIVE)
                    && !SharedHomeSurfaceTargets.accepts(target,IMMERSIVE),"immersive joins only success observation");
            check(!SharedHomeSurfaceTargets.accepts(other,COLOR),"overloads remain exclusive");
            check(!SharedHomeSurfaceTargets.accepts(target,"home_extension"),"unreviewed owners remain rejected");
            for(boolean colorFirst:new boolean[]{true,false})for(boolean closeColorFirst:new boolean[]{true,false})
                for(int round=0;round<20;round++) {
                    hooks.clear();List<Throwable> errors=new ArrayList<>();List<String> events=new ArrayList<>();
                    try(RuntimeServices services=new RuntimeServices(api(),errors::add)) {
                        String first=colorFirst?COLOR:IMMERSIVE,second=colorFirst?IMMERSIVE:COLOR;
                        AutoCloseable a=subscribe(services,target,first,events);
                        AutoCloseable b=subscribe(services,target,second,events);
                        check(hooks.size()==1,"shared physical target");
                        var hook=hooks.get(target);Object receiver=type.getConstructor().newInstance();
                        View row=new View(new android.app.Application());
                        invoke(target,receiver,row,events,false);
                        check(events.equals(List.of("color-before","host","immersive-after","color-after")),"stable before/after ordering: "+events);
                        events.clear();
                        try{invoke(target,receiver,row,events,true);throw new AssertionError("host failure swallowed");}
                        catch(IllegalArgumentException expected){check(expected.getMessage().equals("host fixture"),"native error preserved");}
                        check(events.equals(List.of("color-before","host")),"no successful observers after failed host");
                        // Wrong management entrance cannot bypass reviewed observation/modification separation.
                        try{services.observe(target,"four_page_immersive",m->{});throw new AssertionError("generic bypass");}
                        catch(java.util.concurrent.RejectedExecutionException expected){}
                        AutoCloseable color=colorFirst?a:b,immersive=colorFirst?b:a;
                        (closeColorFirst?color:immersive).close();
                        check(hooks.get(target)==hook,"closing one feature retains its peer's physical target");
                        events.clear();invoke(target,receiver,row,events,false);
                        check(events.equals(closeColorFirst?List.of("host","immersive-after"):List.of("color-before","host","color-after")),"surviving feature remains functional");
                        AutoCloseable last=closeColorFirst?immersive:color;
                        failUnhook=true;
                        try{last.close();throw new AssertionError("expected cleanup failure");}catch(IllegalStateException expected){}
                        check(hooks.size()==1 && used(services,"handles","home_surface_sharing")==1,"failed cleanup retains physical charge");
                        try{subscribe(services,target,closeColorFirst?COLOR:IMMERSIVE,events);throw new AssertionError("pending cleanup bypass");}
                        catch(java.util.concurrent.RejectedExecutionException expected){}
                        last.close();last.close();
                        check(hooks.isEmpty(),"retry releases native hook");
                        for(String owner:List.of(COLOR,IMMERSIVE,"home_surface_sharing"))check(used(services,"handles",owner)==0,"no handle residue: "+owner);
                        check(used(services,"afterSubscriptions",IMMERSIVE)==0 && errors.isEmpty(),"no subscription residue/errors");
                    }
                }
        }
        System.out.println("PASS contacts/preference exact production sharing: 160 enable/close cycles, host once, original args/result/error, stable phases, isolated close, refusal and failed-unhook retry; JVM adapters, not ART/pixels");
    }
}
