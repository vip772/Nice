package com.nice.mm.runtime.plugin;

import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.*;
import java.nio.file.*;

/** Worker-side send adapter. Uses no payment feature state, hooks, queues or deduplication. */
public final class PluginMessages {
    private final PluginOwner owner;
    private final PluginFiles files;
    private final PluginData data;
    PluginMessages(PluginOwner owner,PluginFiles files,PluginData data){this.owner=owner;this.files=files;this.data=data;}
    private Class<?> type(String name) throws ClassNotFoundException{return Class.forName(name,false,owner.application.getClassLoader());}
    private boolean modern() { return owner.feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220; }
    private void check(String talker) throws Exception {
        owner.requireWorker();data.account();
        if(talker==null || talker.isEmpty() || talker.length()>512)throw new IllegalArgumentException("Message recipient");
    }
    public boolean text(String talker,String text) throws Exception {
        check(talker);
        if(text==null || text.isEmpty() || text.length()>32768)throw new IllegalArgumentException("Message text capacity");
        Class<?> requestType=type(modern() ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1"),
                queueType=type(modern() ? "com.tencent.mm.modelbase.s1" : "com.tencent.mm.modelbase.r1"),
                message=type(modern() ? "q61.s0" : "v51.r0");
        Constructor<?> create=message.getDeclaredConstructor(String.class,String.class,int.class,int.class,long.class,String.class);create.setAccessible(true);
        if(!requestType.isAssignableFrom(message))throw new NoSuchMethodException("Message request signature");
        Method queue=type(modern() ? "zp0.j1" : "gp0.j1").getDeclaredMethod("e"),send=queueType.getDeclaredMethod("h",requestType,int.class);
        if(!Modifier.isStatic(queue.getModifiers()) || queue.getReturnType()!=queueType || send.getReturnType()!=boolean.class || Modifier.isStatic(send.getModifiers()))throw new NoSuchMethodException("Message queue signature");
        Object request=create.newInstance(talker,text,1,0,0L,"");
        Object current=HostReflection.invoke(queue,null);owner.check();data.account();
        if(current==null)throw new IllegalStateException("Message queue unavailable");
        return Boolean.TRUE.equals(HostReflection.invoke(send,current,request,0));
    }
    public boolean image(String talker,String relative) throws Exception {
        check(talker);Path file=file(relative,32*1024*1024);
        Class<?> serviceType=type(modern() ? "ep3.c1" : "rn3.a1");
        Method service=type(modern() ? "fi5.n0" : "ph5.n0").getDeclaredMethod("c",Class.class);
        Method send=type(modern() ? "lt5.d5" : "qs5.v5").getDeclaredMethod(modern() ? "Mj" : "ij",
                android.content.Context.class,String.class,String.class,int.class,String.class,String.class,type(modern() ? "w41.l7" : "b41.k7"));
        if(!Modifier.isStatic(service.getModifiers()) || Modifier.isStatic(send.getModifiers()) || send.getReturnType()!=void.class)throw new NoSuchMethodException("Image sender signature");
        Object current=HostReflection.invoke(service,null,serviceType);owner.check();data.account();
        if(!send.getDeclaringClass().isInstance(current))return false;
        HostReflection.invoke(send,current,owner.application,talker,file.toString(),0,"","",null);return true;
    }
    public boolean file(String talker,String relative) throws Exception {
        check(talker);Path source=file(relative,32*1024*1024);
        Class<?> logic=type("com.tencent.mm.pluginsdk.model.app.k0"),messageType=type("com.tencent.mm.opensdk.modelmsg.WXMediaMessage"),fileType=type("com.tencent.mm.opensdk.modelmsg.WXFileObject");
        Method directory=logic.getDeclaredMethod("k"),allocate=logic.getDeclaredMethod("f",String.class,String.class,String.class),send=logic.getDeclaredMethod(modern() ? "F" : "D",messageType,String.class,String.class,String.class,int.class,String.class);
        if(!Modifier.isStatic(directory.getModifiers()) || directory.getReturnType()!=String.class || !Modifier.isStatic(allocate.getModifiers()) || allocate.getReturnType()!=String.class || !Modifier.isStatic(send.getModifiers()) || send.getReturnType()!=int.class)throw new NoSuchMethodException("File sender signature");
        String name=source.getFileName().toString(),ext=name.contains(".")?name.substring(name.lastIndexOf('.')+1):"";
        String dir=(String)HostReflection.invoke(directory,null);
        String destination=(String)HostReflection.invoke(allocate,null,dir,name,ext);
        if(destination==null || destination.isEmpty())return false;
        Path target=Path.of(destination);boolean copied=false,handed=false;
        try {
            Files.createDirectories(target.getParent());
            try(var input=Files.newInputStream(source);var output=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)) {
                copied=true;byte[] buffer=new byte[8192];long copiedBytes=0;int length;
                while((length=input.read(buffer))!=-1) {
                    owner.check();
                    if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException("Message copy cancelled");
                    if((copiedBytes+=length)>32L*1024*1024)throw new java.io.IOException("Message file capacity");
                    output.write(buffer,0,length);
                }
            }
            Object message=messageType.getDeclaredConstructor().newInstance();
            messageType.getField("mediaObject").set(message,fileType.getDeclaredConstructor(String.class).newInstance(target.toString()));
            messageType.getField("title").set(message,name);
            owner.check();data.account();
            Object result=HostReflection.invoke(send,null,message,"wx4310bbd51be7d979","WeChat",talker,2,"Nice_plugin_"+System.nanoTime());
            handed=result instanceof Number value && value.intValue()>=0;return handed;
        } finally {if(copied && !handed)Files.deleteIfExists(target);}
    }
    private Path file(String relative,long max) throws Exception {
        Path file=Path.of(files.path(relative));
        if(!Files.isRegularFile(file) || Files.size(file)==0 || Files.size(file)>max)throw new IllegalArgumentException("Message file capacity");return file;
    }
}
