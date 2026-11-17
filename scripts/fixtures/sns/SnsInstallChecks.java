package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import android.content.ContentValues;
import com.nice.mm.core.feature.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Actual SNS installer/codec/registry. Only Android, native protocol and native method bodies are doubles. */
public final class SnsInstallChecks {
    private static void codec() throws Throwable {
        try (var h = new Harness()) {
            h.apply(false, true);
            var first = node(7,"first"); var second = node(8,"second");
            byte[] before = snapshot(42,10,first,second).toByteArray();
            byte[] incoming = snapshot(42,1,node(8,"second")).toByteArray();
            byte[] savedBefore = before.clone(), savedIncoming = incoming.clone();
            var row = row(42,before); set(row,incoming);
            var merged = decode(row.field_attrBuf);
            check(merged.CommentUserList.size()==2,"partial response must retain cached comment");
            check(merged.CommentCount==2 && merged.CommentUserListCount==2,"both counts derive from incoming snapshot plus restored rows");
            check(merged.CommentUserList.stream().noneMatch(n->n.h.contains(MARK)),"absence/count reduction is not deletion proof");
            check(Arrays.equals(before,savedBefore)&&Arrays.equals(incoming,savedIncoming),"input byte arrays mutated");
            check(first.h.equals("first")&&second.h.equals("second"),"host nodes mutated");
            check(merged.CommentUserList.stream().anyMatch(n->n.r==9000000007L),"server long id must survive codec");
            var changedId = node(77,"first"); changedId.i=first.i;
            row=row(42,snapshot(42,1,first).toByteArray());set(row,snapshot(42,1,changedId).toByteArray());
            merged=decode(row.field_attrBuf);
            check(merged.CommentUserList.size()==1&&!merged.CommentUserList.get(0).h.contains(MARK),"renumbered semantic comment was duplicated or labelled");
            var tombstone=node(7,"first");tombstone.s=1;
            row=row(42,snapshot(42,1,first).toByteArray());
            byte[] tombBytes=snapshot(42,1,tombstone).toByteArray();set(row,tombBytes);merged=decode(row.field_attrBuf);
            check(merged.CommentUserList.get(0).h.equals(MARK+" first")&&merged.CommentUserList.get(0).s==0,"native s=1 must render retained marked comment");
            check(tombstone.s==1&&tombstone.h.equals("first")&&decode(tombBytes).CommentUserList.get(0).s==1,"tombstone input isolation");
            byte[] already=row.field_attrBuf.clone();set(row,already);
            check(Arrays.equals(row.field_attrBuf,already),"identical snapshot must not repeat prefix");
            for(int unconfirmed:new int[]{0,-7}) {
                var local=node(unconfirmed,"local");local.s=1;
                row=row(42,snapshot(42,1,node(unconfirmed,"local")).toByteArray());
                set(row,snapshot(42,1,local).toByteArray());
                check(!decode(row.field_attrBuf).CommentUserList.get(0).h.contains(MARK),"unconfirmed/negative id must not become deleted");
            }
            row=row(42,before);byte[] foreign=snapshot(99,0).toByteArray();set(row,foreign);
            check(Arrays.equals(row.field_attrBuf,foreign),"different post must not inherit comments");
            var author=snapshot(42,0);author.Username="other-author";
            row=row(42,before);foreign=author.toByteArray();set(row,foreign);
            check(Arrays.equals(row.field_attrBuf,foreign),"different author must not inherit comments");
            row=row(42,before);row.field_type=999;set(row,incoming);
            check(Arrays.equals(row.field_attrBuf,incoming),"unsupported content type passed through");
            check(h.errors.isEmpty(),"codec errors "+h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(),"codec cleanup");
        System.out.println("PASS real codec: named fields, uf6 d/h/g/i/m/r/s, missing/count/renumber false positives, tombstone, two counts, byte/object isolation");
    }
    private static void synchronousSignals() throws Throwable {
        try(var h=new Harness()) {
            h.apply(false,true);
            byte[] before=snapshot(42,2,node(7,"first"),node(8,"second")).toByteArray();
            byte[] incoming=snapshot(42,1,node(8,"second")).toByteArray();
            for(int action:new int[]{9,8,11}) {
                var row=row(42,before);
                call(signal("L"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(action,7,42),args->{set(row,incoming);return true;});
                check(decode(row.field_attrBuf).CommentUserList.stream().anyMatch(n->n.h.startsWith(MARK))==(action==9),"f3.L accepts only bundle.f h=9/p comment id");
            }
            var unrelated=row(42,before);
            call(signal("L"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(9,7,99),args->{set(unrelated,incoming);return true;});
            check(decode(unrelated.field_attrBuf).CommentUserList.stream().noneMatch(n->n.h.startsWith(MARK)),"deletion signal post identity");
            // Nested call restores outer deletion; exception exit clears the thread-local.
            var outer=row(42,before);var inner=row(43,snapshot(43,1,node(9,"nested")).toByteArray());
            call(signal("L"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(9,7,42),args->{
                call(signal("L"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(9,9,43),nested->{set(inner,snapshot(43,0).toByteArray());return true;});
                set(outer,incoming);return true;
            });
            check(decode(outer.field_attrBuf).CommentUserList.stream().anyMatch(n->n.m==7&&n.h.startsWith(MARK)),"nested scope must restore outer id");
            var failure=new IllegalStateException("native signal fixture");
            try{call(signal("L"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(9,7,42),args->{throw failure;});throw new AssertionError("native failure lost");}
            catch(IllegalStateException actual){check(actual==failure,"native failure identity");}
            var late=row(42,before);set(late,incoming);
            check(decode(late.field_attrBuf).CommentUserList.stream().noneMatch(n->n.h.startsWith(MARK)),"scope leaked after native failure");
            Method response=com.tencent.mm.plugin.sns.model.r2.class.getMethod("onGYNetEnd",int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class);
            for(int operation:new int[]{4,3})for(int error:new int[]{0,1}) {
                var scene=new com.tencent.mm.plugin.sns.model.r2();scene.f=operation;scene.g=42;scene.i=node(7,"first");
                var row=row(42,before);
                call(response,scene,new Object[]{0,error,0,"",new com.tencent.mm.network.y0(),new byte[0]},args->{set(row,incoming);return null;});
                check(decode(row.field_attrBuf).CommentUserList.stream().anyMatch(n->n.h.startsWith(MARK))==(operation==4&&error==0),"r2 success operation4 only");
            }
            var row=row(42,before);set(row,incoming);
            check(decode(row.field_attrBuf).CommentUserList.stream().noneMatch(n->n.h.startsWith(MARK)),"r2 scope escaped callback");
            check(h.errors.isEmpty(),"signal callback errors "+h.errors);
        }
        System.out.println("PASS f3.L native synchronous deletion scope, nested restoration, host exception identity, r2 successful operation4 and exit isolation");
    }
    private static void lifecycle() throws Throwable {
        for(int mode=1;mode<=3;mode++)try(var h=new Harness()) {
            h.apply(false,false);check(RuntimeHookChecks.hooks.isEmpty(),"default off");
            for(int cycle=0;cycle<20;cycle++) {
                h.apply((mode&1)!=0,(mode&2)!=0);
                check(RuntimeHookChecks.hooks.containsKey(setter())==((mode&2)!=0),"comment installer switch independence");
                check(RuntimeHookChecks.hooks.containsKey(signal("R"))==((mode&1)!=0),"moment installer switch independence");
                var saved=new HashMap<>(RuntimeHookChecks.hooks);h.apply(false,false);
                check(RuntimeHookChecks.hooks.isEmpty(),"full close must release hooks");
                if((mode&2)!=0) {
                    byte[] old=snapshot(42,1,node(7,"cached")).toByteArray(),next=snapshot(42,0).toByteArray();
                    var row=row(42,old);var nativeCalls=new AtomicInteger();
                    call(saved.get(setter()),setter(),row,new Object[]{next},args->{nativeCalls.incrementAndGet();row.setAttrBuf((byte[])args[0]);return null;});
                    check(nativeCalls.get()==1&&Arrays.equals(row.field_attrBuf,next),"late old-generation callback must pass through unchanged");
                }
            }
            check(h.errors.isEmpty(),"lifecycle errors "+h.errors);
        }
        // Fail after several installed hooks, rather than only failing the first registration.
        AtomicInteger installs=new AtomicInteger();XposedInterface base=RuntimeHookChecks.api();
        XposedInterface failFourth=(XposedInterface)Proxy.newProxyInstance(SnsInstallChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.class},(self,method,args)->{
            if(method.getName().equals("hook")&&installs.incrementAndGet()==4)throw new IllegalStateException("fourth native install");
            try{return method.invoke(base,args);}catch(InvocationTargetException failure){throw failure.getCause();}
        });
        try(var h=new Harness(failFourth)) {
            h.config.put(SnsAntiRecallSettings.ENABLED.id(),true);h.config.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(),true);
            h.registry.apply(h.config,3180);
            check("FAILED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)),"partial installation must fail");
            check(RuntimeHookChecks.hooks.isEmpty(),"partial installation rollback leaked hooks");
            check(!h.errors.isEmpty(),"installation failure not reported");
            h.apply(false,false);h.errors.clear();h.apply(true,true);
            check(h.errors.isEmpty(),"retry install failed");
        }
        XposedInterface replacementFailure=(XposedInterface)Proxy.newProxyInstance(
                SnsInstallChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.class},(self,method,args)->{
            if(method.getName().equals("hook")&&args[0].equals(SnsReplacementChecks.replacement()))
                throw new IllegalStateException("replacement install");
            try{return method.invoke(base,args);}catch(InvocationTargetException failure){throw failure.getCause();}
        });
        try(var h=new Harness(replacementFailure)) {
            h.config.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(),true);
            h.registry.apply(h.config,3180);
            check("FAILED".equals(h.registry.states().get(SnsAntiRecallSettings.ID)),"replacement failure must fail closed");
            check(RuntimeHookChecks.hooks.isEmpty(),"replacement install failure leaked existing hooks");
        }
        check(RuntimeHookChecks.hooks.isEmpty(),"installer final cleanup");
        System.out.println("PASS real installer default off, comments-only/moments-only/both each 20 cycles, closed-generation callback, fourth-install rollback and recovery");
    }
    private static void visibility() throws Throwable {
        try(var h=new Harness()) {
            h.apply(true,false);
            var row=row(42,snapshot(42,1,node(7,"cached")).toByteArray());row.field_sourceType=0;
            var method=row.getClass().getMethod("convertTo");
            var converted=(ContentValues)call(method,row,new Object[0],args->row.convertTo());
            check(!converted.containsKey("sourceType"),"sourceType zero must retain cached visibility");
            check(row.field_sourceType==0,"host field must stay untouched");
            for(Class<?> type:List.of(com.tencent.wcdb.database.SQLiteDatabase.class,com.tencent.wcdb.compat.SQLiteDatabase.class,android.database.sqlite.SQLiteDatabase.class)) {
                var update=type.getMethod("updateWithOnConflict",String.class,ContentValues.class,String.class,String[].class,int.class);
                var values=new ContentValues();values.put("sourceType",0);values.put("type",1);values.put("content",new byte[]{42,0});
                Object[] args={"SnsInfo",values,"snsId=?",new String[]{"42"},0};
                call(update,type.getConstructor().newInstance(),args,actual->{
                    var copy=(ContentValues)actual[1];check(copy!=values&&!copy.containsKey("sourceType"),"visibility input copy isolation");
                    check(MARK.equals(com.nice.mm.core.feature.SnsWire.parse(copy.getAsByteArray("content")).text(5)),"retained caption must follow reference display rule");return 1;
                });
                check(values.containsKey("sourceType"),"original ContentValues mutated");
            }
            check(h.errors.isEmpty(),"visibility errors "+h.errors);
        }
        System.out.println("PASS sourceType0 reference retention hint and native ContentValues copy isolation on three backends");
    }
    public static void main(String[] args) throws Throwable {
        codec();synchronousSignals();lifecycle();visibility();SnsPostChecks.run();
        check(RuntimeHookChecks.hooks.isEmpty(),"final SNS hooks");
    }
}
