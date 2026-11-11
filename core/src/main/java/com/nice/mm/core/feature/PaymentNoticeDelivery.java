package com.nice.mm.core.feature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Generation-local notification outbox. Retries are event-driven, never polled.
 * Completed keys remain deduplicated until close; admission never evicts them.
 */
public final class PaymentNoticeDelivery implements AutoCloseable {
    public interface Completion {
        void complete(boolean system, boolean success);
        default boolean isActive() { return true; }
    }
    public interface Wakeup { boolean schedule(long delayMillis, Runnable action); }
    public interface Sender { void send(Notice notice, boolean system, boolean toast, Completion completion); }
    public static final class Notice {
        public final String title, text, toastText, talker, nativeUrl, soundUri, failureKey;
        public final int salt;
        public final boolean system, toast, sound, vibrate;
        public Notice(String title, String text, String toastText, String talker, String nativeUrl,
                      int salt, boolean system, boolean toast, boolean sound, boolean vibrate, String soundUri) {
            this(title,text,toastText,talker,nativeUrl,salt,system,toast,sound,vibrate,soundUri,"");
        }
        public Notice(String title, String text, String toastText, String talker, String nativeUrl,
                      int salt, boolean system, boolean toast, boolean sound, boolean vibrate, String soundUri, String failureKey) {
            this.failureKey=failureKey;
            this.title=title; this.text=text; this.toastText=toastText; this.talker=talker;
            this.nativeUrl=nativeUrl; this.salt=salt; this.system=system; this.toast=toast;
            this.sound=sound; this.vibrate=vibrate; this.soundUri=soundUri;
        }
        private long characters() { return length(title)+length(text)+length(toastText)+length(talker)+length(nativeUrl)+length(soundUri)+length(failureKey); }
    }
    private static final class Entry {
        final String key;
        Notice notice;
        long bytes;
        boolean systemDone, toastDone, busy;
        int attempts;
        Entry(String key, Notice notice, long bytes) {
            this.key=key; this.notice=notice; this.bytes=bytes;
            systemDone=!notice.system; toastDone=!notice.toast;
        }
    }
    private final Map<String,Entry> entries = new LinkedHashMap<>();
    private final Sender sender;
    private final Wakeup wakeup;
    private boolean retryQueued;
    private int retryRound;
    private long bytes;
    private int pending;
    private boolean closed;
    public PaymentNoticeDelivery(Sender sender) { this(sender, null); }
    public PaymentNoticeDelivery(Sender sender, Wakeup wakeup) { this.sender=sender; this.wakeup=wakeup; }
    /** False means explicit rejection. An already admitted key is a successful no-op. */
    public boolean offer(String key, Notice notice) {
        synchronized(this) {
            if(closed || key==null || key.isEmpty() || key.length()>8192) return false;
            if(!entries.containsKey(key)) {
                long size=length(key)*2+notice.characters()*2+256;
                if(notice.characters()>32768 || entries.size()>=512 || pending>=64 || bytes+size>2*1024*1024) return false;
                entries.put(key,new Entry(key,notice,size)); bytes+=size; pending++; retryRound=0;
            }
        }
        replay();
        armRetry();
        return true;
    }
    /** Suppress an admitted event permanently for this generation. Late receipts are ignored.
     * Keep a small tombstone so a later duplicate cannot recreate the failed event.
     */
    public synchronized boolean suppress(String key) {
        if(closed || key==null || key.isEmpty() || key.length()>8192) return false;
        Entry old=entries.get(key);
        if(old!=null) {
            bytes-=old.bytes;
            if(old.notice!=null) pending--;
        } else if(entries.size()>=512 || bytes+length(key)*2+64>2*1024*1024) return false;
        Entry marker=new Entry(key,new Notice("","","","","",0,false,false,false,false,""),length(key)*2+64);
        marker.notice=null;
        entries.put(key,marker); bytes+=marker.bytes;
        return true;
    }
    /** At most four attempts per event; callback failure never recursively reschedules. */
    public void replay() {
        List<Entry> ready=new ArrayList<>(4);
        synchronized(this) {
            if(closed) return;
            for(Entry entry:entries.values()) {
                if(entry.notice!=null && !entry.busy && entry.attempts<4) {
                    entry.busy=true; entry.attempts++; ready.add(entry);
                    if(ready.size()==4) break;
                }
            }
        }
        synchronized(this) {
            // Rotate attempts behind other admitted entries to avoid starving later failures.
            if (!closed) for (Entry entry : ready) {
                if (entries.get(entry.key)==entry) { entries.remove(entry.key); entries.put(entry.key, entry); }
            }
        }
        for(Entry entry:ready) dispatch(entry);
    }
    private void dispatch(Entry entry) {
        Notice notice;
        boolean system,toast;
        synchronized(this) {
            if(closed || entries.get(entry.key)!=entry) return;
            notice=entry.notice; system=!entry.systemDone; toast=!entry.toastDone;
        }
        final class Attempt implements Completion {
            boolean systemReturned=!system, toastReturned=!toast;
            @Override public boolean isActive() {
                synchronized(PaymentNoticeDelivery.this) {
                    return !closed && entries.get(entry.key)==entry && entry.notice!=null;
                }
            }
            @Override public void complete(boolean channel, boolean success) {
                synchronized(PaymentNoticeDelivery.this) {
                    if(closed || entries.get(entry.key)!=entry) return;
                    if(channel) { if(systemReturned) return; systemReturned=true; if(success) entry.systemDone=true; }
                    else { if(toastReturned) return; toastReturned=true; if(success) entry.toastDone=true; }
                    if(systemReturned && toastReturned) {
                        entry.busy=false;
                        if(entry.systemDone && entry.toastDone) {
                            bytes-=entry.bytes; entry.bytes=length(entry.key)*2+64; bytes+=entry.bytes;
                            entry.notice=null; pending--;
                        }
                    }
                }
                armRetry();
            }
        }
        Attempt attempt=new Attempt();
        if(!system && !toast) { attempt.systemReturned=false; attempt.complete(true,true); return; }
        try { sender.send(notice,system,toast,attempt); }
        catch(RuntimeException failure) { attempt.complete(true,false); attempt.complete(false,false); }
    }
    private void armRetry() {
        long delay;
        synchronized(this) {
            if(closed || wakeup==null || retryQueued || retryRound>=64) return;
            boolean waiting=false;
            for(Entry entry:entries.values()) if(entry.notice!=null && !entry.busy && entry.attempts<4) { waiting=true; break; }
            if(!waiting) return;
            retryQueued=true;
            delay=1000L << Math.min(2,retryRound++);
        }
        boolean accepted;
        try { accepted=wakeup.schedule(delay, () -> {
            synchronized(PaymentNoticeDelivery.this) { retryQueued=false; if(closed) return; }
            replay(); armRetry();
        }); } catch(RuntimeException rejected) { accepted=false; }
        if(!accepted) synchronized(this) { retryQueued=false; }
    }
    @Override public synchronized void close() { closed=true; entries.clear(); bytes=0; pending=0; }
    private static long length(String value) { return value==null?0:value.length(); }
}
