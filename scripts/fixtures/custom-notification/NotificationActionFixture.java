package com.nice.mm.runtime;

import android.os.Looper;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Native host boundary records and deterministic gates; no notification business implementation. */
public final class NotificationActionFixture {
    private NotificationActionFixture(){}
    public record Sent(String talker,String content,String account){}
    public record Lookup(String talker,long serverId){}
    public static final List<Sent> textAttempts=new CopyOnWriteArrayList<>(),textSent=new CopyOnWriteArrayList<>(),
        xmlAttempts=new CopyOnWriteArrayList<>(),xmlSent=new CopyOnWriteArrayList<>();
    public static final List<String> readAttempts=new CopyOnWriteArrayList<>(),readMarked=new CopyOnWriteArrayList<>(),
        conversationQueries=new CopyOnWriteArrayList<>();
    public static final List<Lookup> lookups=new CopyOnWriteArrayList<>();
    public static final List<Long> voiceSaved=new CopyOnWriteArrayList<>();
    public static final List<String> databaseWrites=new CopyOnWriteArrayList<>(),dndQueries=new CopyOnWriteArrayList<>();
    public static volatile boolean redPacketAlert;
    public static volatile com.tencent.mm.storage.e9 voiceMessage;
    public static volatile boolean textAccepted=true,xmlAccepted=true,readAccepted=true,throwText,throwXml,throwRead;
    public static volatile com.tencent.mm.storage.e9 lookupOverride;
    public static volatile String gatedOperation="";
    public static volatile CountDownLatch entered,release;
    public static void reset(){
        if(release!=null&&release.getCount()!=0)throw new AssertionError("previous native action still blocked");
        if(android.app.PendingIntent.created.stream().anyMatch(p->!p.cancelled))throw new AssertionError("previous notification still owns uncancelled PendingIntents");
        textAttempts.clear();textSent.clear();xmlAttempts.clear();xmlSent.clear();readAttempts.clear();readMarked.clear();
        conversationQueries.clear();lookups.clear();voiceSaved.clear();databaseWrites.clear();dndQueries.clear();redPacketAlert=false;voiceMessage=null;lookupOverride=null;
        textAccepted=xmlAccepted=readAccepted=true;throwText=throwXml=throwRead=false;entered=release=null;gatedOperation="";
        android.app.PendingIntent.created.clear();
    }
    public static void block(String operation){gatedOperation=operation;entered=new CountDownLatch(1);release=new CountDownLatch(1);}
    public static void awaitEntered()throws Exception{if(!entered.await(5,TimeUnit.SECONDS))throw new AssertionError("native action gate never reached: "+gatedOperation);}
    public static void unblock(){if(release!=null)release.countDown();}
    public static void boundary(String operation){
        if(Looper.myLooper()==Looper.getMainLooper())throw new AssertionError("native "+operation+" on UI");
        if(!operation.equals(gatedOperation)||entered==null)return;
        CountDownLatch open=release;entered.countDown();boolean interrupted=false;
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        try{
            while(open.getCount()!=0){try{if(!open.await(Math.max(1,end-System.nanoTime()),TimeUnit.NANOSECONDS))throw new AssertionError("native action gate timeout");}
                catch(InterruptedException expected){interrupted=true;}}
        }finally{if(interrupted)Thread.currentThread().interrupt();}
    }
    public static boolean text(String talker,String content){
        Sent value=new Sent(talker,content,b41.y1.account);textAttempts.add(value);boundary("text");
        if(throwText)throw new IllegalStateException("fixture text transport failure");
        if(textAccepted)textSent.add(value);return textAccepted;
    }
    public static boolean xml(String talker,String content){
        Sent value=new Sent(talker,content,b41.y1.account);xmlAttempts.add(value);boundary("xml");
        if(throwXml)throw new IllegalStateException("fixture XML transport failure");
        if(xmlAccepted)xmlSent.add(value);return xmlAccepted;
    }
    public static boolean read(String talker){
        readAttempts.add(talker);boundary("read");if(throwRead)throw new IllegalStateException("fixture read failure");
        if(readAccepted)readMarked.add(talker);return readAccepted;
    }
}
