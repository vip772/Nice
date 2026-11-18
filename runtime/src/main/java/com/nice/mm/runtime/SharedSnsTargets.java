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
    private static final class Callback { final String owner; final FeatureInterceptor action; boolean active=true; Callback(String o, FeatureInterceptor a){owner=o;action=a;} }
    private static final class Target { Callback[] callbacks=new Callback[0]; AutoCloseable hook; }
    private final Map<Executable,Target> targets=new HashMap<>(); private final Installer installer; private final ResourceBudget handles; private final Consumer<Throwable> errors;
    SharedSnsTargets(Installer i, ResourceBudget h, Consumer<Throwable> e){installer=i;handles=h;errors=e;}
    static boolean owner(String f){return com.nice.mm.core.feature.SnsFakeSettings.owns(f);}
    static boolean accepts(Executable x,String f){
        if(!owner(f)||!(x instanceof Method m))return false;
        String n=m.getName(), c=m.getDeclaringClass().getName(); Class<?>[] p=m.getParameterTypes();
        if(c.equals("com.tencent.mm.plugin.sns.storage.SnsInfo")&& !Modifier.isStatic(m.getModifiers()) && n.equals("convertFrom")&&p.length==1&&(p[0].equals(android.database.Cursor.class)||p[0].equals(android.content.ContentValues.class)))return true;
        if(c.equals("com.tencent.mm.plugin.sns.model.h6")&&Modifier.isStatic(m.getModifiers())&&(n.equals("m")||n.equals("o")||n.equals("r")))return true;
        return false;
    }
    static boolean acceptsAfter(Executable x,String f){
        return owner(f)&&x instanceof Method m&&m.getDeclaringClass().getName().equals("com.tencent.mm.plugin.sns.storage.f2")&&m.getName().equals("x4");
    }
    AutoCloseable subscribe(Executable method,String feature,FeatureInterceptor action)throws Exception{return add(method,feature,action);}
    AutoCloseable subscribeAfter(Executable method,String feature,Consumer<FeatureInvocation> after)throws Exception{
        return add(method,feature,call->{Object result=call.proceed(); after.accept(new FeatureInvocation(){public Object receiver(){return call.receiver();}public Object argument(int i){return call.argument(i);}public int argumentCount(){return call.argumentCount();}public Object result(){return result;}public void argument(int i,Object v){throw new UnsupportedOperationException();}public Object proceed(){throw new UnsupportedOperationException();}public Object proceedWith(Object r,Object[] a){throw new UnsupportedOperationException();}});return result;});
    }
    private AutoCloseable add(Executable method,String feature,FeatureInterceptor action)throws Exception{
        Callback cb=new Callback(feature,action); AutoCloseable quota=handles.reserve(feature,1); Target t; boolean fresh=false;
        synchronized(targets){t=targets.get(method);if(t==null){t=new Target();targets.put(method,t);fresh=true;} if(Arrays.stream(t.callbacks).anyMatch(x->x.owner.equals(feature)))throw new IllegalStateException("SNS owner duplicate");}
        try{
            Callback[] next=Arrays.copyOf(t.callbacks,t.callbacks.length+1);next[next.length-1]=cb;
            Target installedTarget = t;
            if(fresh)t.hook=installer.install(method,call->invoke(installedTarget.callbacks,0,call));
            synchronized(targets){t.callbacks=next;}
            Target target=t;return ()->{synchronized(targets){cb.active=false;target.callbacks=Arrays.stream(target.callbacks).filter(x->x!=cb).toArray(Callback[]::new);if(target.callbacks.length==0)target.hook.close();if(target.callbacks.length==0)targets.remove(method);}quota.close();};
        }catch(Throwable e){synchronized(targets){if(fresh)targets.remove(method);}quota.close();if(e instanceof Exception x)throw x;throw new IllegalStateException(e);}
    }
    private Object invoke(Callback[] cs,int i,FeatureInvocation call)throws Throwable{
        if(i>=cs.length)return call.proceed();Callback cb=cs[i];if(!cb.active)return invoke(cs,i+1,call);
        try{return cb.action.invoke(new FeatureInvocation(){boolean done;Object result;public Object receiver(){return call.receiver();}public Object argument(int n){return call.argument(n);}public int argumentCount(){return call.argumentCount();}public void argument(int n,Object v){call.argument(n,v);}public Object result(){return result;}public Object proceed()throws Throwable{if(done)throw new IllegalStateException();done=true;result=invoke(cs,i+1,call);return result;}public Object proceedWith(Object r,Object[] a)throws Throwable{if(r!=receiver())throw new IllegalArgumentException();for(int n=0;n<a.length;n++)argument(n,a[n]);return proceed();}});}catch(Throwable e){try{errors.accept(e);}catch(Throwable ignored){}return call.proceed();}
    }
}
