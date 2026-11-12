package com.nice.mm.runtime.plugin;

import android.view.*;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Lazily installed 3180 menu adapter. Two shared platform targets, plugin-owned entries. */
public final class PluginMenus implements AutoCloseable {
    private final FeatureContext feature;
    private final ClassLoader loader;
    private final Map<Integer,Entry> entries=new ConcurrentHashMap<>();
    private final AtomicInteger ids=new AtomicInteger(0x4e490000);
    private final Map<MenuItem,Map<String,String>> bindings=Collections.synchronizedMap(new WeakHashMap<>());
    private final List<AutoCloseable> hooks=new ArrayList<>();
    private Class<?> messageType;
    private Field talker,content,id;
    private volatile boolean closed;
    private record Entry(PluginOwner owner,String title,String callback) {}
    PluginMenus(FeatureContext feature,ClassLoader loader){this.feature=feature;this.loader=loader;}
    public synchronized AutoCloseable add(PluginOwner owner,String title,String callback) throws Exception {
        owner.requireWorker();
        if(closed || entries.size()>=16 || title==null || title.length()>40 || callback==null || !callback.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))
            throw new IllegalArgumentException("Message menu capacity");
        if(hooks.isEmpty()) install();
        int itemId=ids.incrementAndGet();Entry entry=new Entry(owner,title,callback);entries.put(itemId,entry);
        return ()->{
            synchronized(PluginMenus.this){
                entries.remove(itemId,entry);
                if(entries.isEmpty())uninstall();
            }
        };
    }
    private void install() throws Exception {
        messageType=Class.forName("com.tencent.mm.storage.e9",false,loader);
        talker=HostReflection.findField(messageType,"field_talker");content=HostReflection.findField(messageType,"field_content");id=HostReflection.findField(messageType,"field_msgId");
        Class<?> menu=Class.forName("kj5.i4",false,loader);
        Method create=Class.forName("com.tencent.mm.ui.chatting.viewitems.o0",false,loader).getDeclaredMethod("a",menu,View.class,ContextMenu.ContextMenuInfo.class);
        Method click=Class.forName("com.tencent.mm.ui.chatting.viewitems.r0",false,loader).getDeclaredMethod("onMMMenuItemSelected",MenuItem.class,int.class);
        if(create.getReturnType()!=void.class || click.getReturnType()!=void.class || Modifier.isStatic(create.getModifiers()) || Modifier.isStatic(click.getModifiers()) || !Menu.class.isAssignableFrom(menu))
            throw new NoSuchMethodException("Message menu 3180 signature");
        try {
            hooks.add(feature.exclusiveModification(create,call->{
                Object result=call.proceed();
                try { if(!closed && !entries.isEmpty() && call.argument(0) instanceof Menu target && call.argument(1) instanceof View view) {
                    bindings.clear();
                    Map<String,String> message=snapshot(view.getTag());
                    if(message!=null)for(var item:entries.entrySet()) {
                        Entry entry=item.getValue();if(!entry.owner.active())continue;
                        MenuItem added=target.add(0,item.getKey(),0,entry.title);bindings.put(added,message);
                    }
                }
                } catch(Exception failure) {feature.report(failure);}
                return result;
            }));
            hooks.add(feature.exclusiveModification(click,call->{
                if(!closed && call.argument(0) instanceof MenuItem item) {
                    Entry entry=entries.get(item.getItemId());
                    if(entry!=null) {
                        Map<String,String> message=bindings.remove(item);
                        if(message!=null && entry.owner.active())entry.owner.event(entry.callback,new HashMap<>(message));
                        return null;
                    }
                }
                return call.proceed();
            }));
        } catch(Exception failure) {uninstall();throw failure;}
    }
    /** Menu-open only, depth/node/field limits. Never scans a view tree or queries the DB here. */
    private Map<String,String> snapshot(Object tag) {
        try {
            Object nativeMessage=find(tag,new IdentityHashMap<>(),0,new int[]{0});
            if(nativeMessage==null)return null;
            String room=(String)talker.get(nativeMessage);String text=(String)content.get(nativeMessage);
            long messageId=((Number)id.get(nativeMessage)).longValue();
            if(room==null || room.length()>512 || messageId<=0)return null;
            return Map.of("talker",room,"messageId",Long.toString(messageId),"content",text==null?"":text.substring(0,Math.min(16384,text.length())));
        } catch(Exception failure){feature.report(failure);return null;}
    }
    private Object find(Object source,IdentityHashMap<Object,Boolean> seen,int depth,int[] nodes) throws Exception {
        if(source==null || depth>4 || ++nodes[0]>64 || seen.put(source,true)!=null)return null;
        if(messageType.isInstance(source))return source;
        Class<?> type=source.getClass();
        if(type.getName().startsWith("java.") || type.getName().startsWith("android."))return null;
        int fields=0;
        for(Class<?> current=type;current!=null && current!=Object.class;current=current.getSuperclass()) {
            for(Field field:current.getDeclaredFields()) {
                if(++fields>64)return null;
                if(Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive() || field.getType()==String.class)continue;
                field.setAccessible(true);Object found=find(field.get(source),seen,depth+1,nodes);if(found!=null)return found;
            }
        }
        return null;
    }
    private synchronized void uninstall() throws Exception {
        Exception error=null;
        for(AutoCloseable hook:new ArrayList<>(hooks)) {
            try{hook.close();hooks.remove(hook);}catch(Exception failure){error=failure;}
        }
        bindings.clear();
        if(error!=null)throw error;
    }
    @Override public void close() throws Exception {closed=true;entries.clear();uninstall();}
}