package com.nice.mm.runtime.plugin;

import android.graphics.Bitmap;
import android.view.*;
import bsh.BshMethod;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Lazily installed menu adapter. Two shared platform targets, plugin-owned entries. */
public final class PluginMenus implements AutoCloseable {
    private final FeatureContext feature;
    private final ClassLoader loader;
    private final Runnable retired;
    private final Map<Integer,Entry> entries=new ConcurrentHashMap<>();
    private final AtomicInteger ids=new AtomicInteger(0x4e490000);
    private final Map<MenuItem,Map<String,String>> bindings=Collections.synchronizedMap(new WeakHashMap<>());
    private final List<AutoCloseable> hooks=new ArrayList<>();
    private Class<?> messageType;
    private Field talker,content,id;
    private volatile PlMessageMenus pl;
    private volatile boolean closed;
    private boolean installed;
    private record Entry(PluginOwner owner,String title,String callback) {}
    PluginMenus(FeatureContext feature, ClassLoader loader, Runnable retired) {
        this.feature=feature; this.loader=loader; this.retired=retired;
    }
    public synchronized AutoCloseable add(PluginOwner owner,String title,String callback) throws Exception {
        owner.requireWorker();
        if(closed || entries.size()>=16 || title==null || title.length()>40 || callback==null || !callback.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))
            throw new IllegalArgumentException("Message menu capacity");
        ensureInstalled();
        int itemId=ids.incrementAndGet();Entry entry=new Entry(owner,title,callback);entries.put(itemId,entry);
        return ()->{
            synchronized(PluginMenus.this){
                entries.remove(itemId,entry);
                if(idle())uninstall();
            }
        };
    }
    PlMessageMenus.Handle addPl(PluginOwner owner, String title, String iconPath, boolean front,
            java.util.function.Consumer<?> consumer, PluginFiles files) throws Exception {
        owner.requireEnteredWorker();
        String label = PlMessageMenus.title(title);
        if (label == null || consumer == null) return null;
        BshMethod callback = owner.capturePlDialog(consumer, t.mma.hooks.items.script.ScriptMessageBean.class);
        synchronized (this) {
            if (closed || owner.feature != feature) throw new IllegalStateException("Message menus closed");
            if (pl == null) pl = new PlMessageMenus(this, loader, feature.hostProfile());
            pl.sweep();
            pl.requireSlot(owner);
        }
        Bitmap icon = null;
        if (iconPath != null && !PlScriptSettings.isBlank(iconPath)) try {
            icon = PlPlusIcon.read(owner, files, PlScriptCompatibility.trimSpaces(iconPath));
        } catch (java.io.IOException | IllegalArgumentException unavailable) {
            // Like PL, keep a text action when its optional icon cannot be loaded.
        }
        synchronized (this) {
            if (closed) throw new IllegalStateException("Message menus closed");
            pl.requireSlot(owner);
            ensureInstalled();
            return pl.add(owner, label, front, callback, icon);
        }
    }
    void removePl(PlMessageMenus.Entry entry) {
        entry.disable();
        retired.run();
    }
    void removePlOwner(PluginOwner owner) {
        PlMessageMenus adapter = pl;
        if (adapter != null) { adapter.removeOwner(owner); retired.run(); }
    }
    private synchronized boolean idle() { return entries.isEmpty() && (pl == null || pl.idle()); }
    void releaseIdle() {
        synchronized (this) {
            if (pl != null) pl.sweep();
            if (idle()) try { uninstall(); }
            catch (Exception failure) { feature.reportCleanup(failure); }
        }
    }
    private void ensureInstalled() throws Exception {
        if (!installed) {
            uninstall(); // Retry a failed partial install before attempting the same target again.
            install();
        }
    }
    private void install() throws Exception {
        boolean modern = feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220;
        messageType=Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9",false,loader);
        talker=HostReflection.findField(messageType,"field_talker");content=HostReflection.findField(messageType,"field_content");id=HostReflection.findField(messageType,"field_msgId");
        Class<?> menu=Class.forName(modern ? "ak5.h4" : "kj5.i4",false,loader);
        Method create=Class.forName("com.tencent.mm.ui.chatting.viewitems.o0",false,loader).getDeclaredMethod("a",menu,View.class,ContextMenu.ContextMenuInfo.class);
        Method click=Class.forName("com.tencent.mm.ui.chatting.viewitems.r0",false,loader).getDeclaredMethod("onMMMenuItemSelected",MenuItem.class,int.class);
        if(create.getReturnType()!=void.class || click.getReturnType()!=void.class || Modifier.isStatic(create.getModifiers()) || Modifier.isStatic(click.getModifiers()) || !Menu.class.isAssignableFrom(menu))
            throw new NoSuchMethodException("Message menu signature");
        try {
            hooks.add(feature.exclusiveModification(create,call->{
                Object result=call.proceed();
                if (closed || !(call.argument(0) instanceof Menu target) || !(call.argument(1) instanceof View view)) return result;
                try {
                    if (!entries.isEmpty()) {
                        bindings.clear();
                        Map<String,String> message=snapshot(view.getTag());
                        if(message!=null)for(var item:entries.entrySet()) {
                            Entry entry=item.getValue();if(!entry.owner.active())continue;
                            MenuItem added=target.add(0,item.getKey(),0,entry.title);bindings.put(added,message);
                        }
                    }
                } catch(Exception failure) {feature.report(failure);}
                PlMessageMenus adapter = pl;
                if (adapter != null) try { adapter.create(target, view); }
                catch (Exception | LinkageError failure) { feature.report(new IllegalStateException("PL message menu creation unavailable")); }
                return result;
            }));
            hooks.add(feature.exclusiveModification(click,call->{
                if(!closed && call.argument(0) instanceof MenuItem item) {
                    PlMessageMenus adapter = pl;
                    if (adapter != null && PlMessageMenus.ownsId(item.getItemId())) {
                        try { adapter.click(item.getItemId()); }
                        catch (Exception | LinkageError failure) { feature.report(new IllegalStateException("PL message menu selection unavailable")); }
                        return null;
                    }
                    Entry entry=entries.get(item.getItemId());
                    if(entry!=null) {
                        Map<String,String> message=bindings.remove(item);
                        if(message!=null && entry.owner.active())entry.owner.event(entry.callback,new HashMap<>(message));
                        return null;
                    }
                }
                return call.proceed();
            }));
            installed = true;
        } catch(Exception | Error failure) {
            try { uninstall(); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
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
        installed = false;
        Exception error = null;
        for (AutoCloseable hook : new ArrayList<>(hooks)) {
            try {
                hook.close();
                if (hook instanceof DeferredCleanup deferred && !deferred.cleanupComplete())
                    throw new IllegalStateException("Message menu hook cleanup pending");
                hooks.remove(hook);
            } catch (Exception failure) {
                if (error == null) error = failure; else error.addSuppressed(failure);
            }
        }
        bindings.clear();
        if (error != null) throw error;
    }
    @Override public synchronized void close() throws Exception {
        closed = true;
        entries.clear();
        if (pl != null) pl.clear();
        uninstall();
    }
}
