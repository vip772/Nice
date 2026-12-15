package com.nice.mm.runtime;

import static com.nice.mm.runtime.CustomNotificationChecks.*;
import static com.nice.mm.runtime.NotificationActionFixture.*;
import static com.nice.mm.runtime.NotificationJvmBridge.*;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import java.io.StringReader;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

/** Drives real installed receivers, delivery, read adapter and text/XML senders through native ABI doubles. */
public final class CustomNotificationActionChecks {
    static final String TAG="Nice.custom_notification",TOKEN="nice.custom_notification.token",TALKER="nice.custom_notification.talker";
    static final String READ="com.nice.mm.CUSTOM_NOTIFICATION_READ",REPLY="com.nice.mm.CUSTOM_NOTIFICATION_REPLY",INPUT="nice.custom_notification.reply";
    private CustomNotificationActionChecks(){}
    static void await(BooleanSupplier condition,String label)throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        do {Handler.drain();if(condition.getAsBoolean())return;Thread.sleep(1);}while(System.nanoTime()<end);
        check(false,label);
    }
    static List<Notification> active(String talker){return NM.active.values().stream().filter(n->n.extras.getBoolean("nice.custom_notification",false)&&talker.equals(n.extras.getString(TALKER))).toList();}
    static Notification current(String talker){var matches=active(talker);check(matches.size()==1,"one active notice for "+talker);return matches.get(0);}
    static NotificationManager.Key key(Notification notice){return NM.active.entrySet().stream().filter(e->e.getValue()==notice).map(Map.Entry::getKey).findFirst().orElseThrow();}
    static BroadcastReceiver receiver(){check(Context.receivers.size()==1,"real notification receiver registered exactly once");return Context.receivers.iterator().next();}
    static Notification.Action action(Notification notice,boolean reply){
        var matches=Arrays.stream(notice.actions).filter(a->(reply?REPLY:READ).equals(a.actionIntent.intent.getAction())).toList();
        check(matches.size()==1,"one actual "+(reply?"reply":"read")+" action");return matches.get(0);
    }
    static Intent copy(Intent source){Intent result=new Intent(source.getAction());result.extras.putAll(source.extras);return result;}
    static Intent receipt(Notification notice,boolean reply,String text){
        Intent intent=copy(action(notice,reply).actionIntent.intent);
        if(reply&&text!=null){var results=new Bundle();results.putCharSequence(INPUT,text);intent.extras.putBundle("results",results);}
        return intent;
    }
    static Intent forged(Notification notice,boolean reply){return new Intent(reply?REPLY:READ).putExtra(TALKER,notice.extras.getString(TALKER)).putExtra(TOKEN,notice.extras.getString(TOKEN)).putExtra("id",key(notice).id());}
    static void receive(BroadcastReceiver receiver,Intent intent)throws Throwable{mainThread(a->{receiver.onReceive(APP,intent);return null;});}
    static void receive(Run run,Intent intent)throws Throwable{receive(receiver(),intent);run.settle();}
    static RuleDraft actionable(String talker){return draft(talker).with("mergeByTalker",true).with("markRead",true).with("quickReply",true);}
    static void publishDuringBlockedReply(com.tencent.mm.storage.e9 message)throws Throwable {
        long before=moduleCount();Notification previous=current(message.field_talker);
        invoke(addMsg(),null,new Object[]{new com.tencent.mm.modelbase.p0(new pc5.k4()),new pc5.p35(),null},a->new com.tencent.mm.modelbase.q0(message));
        SystemClock.advance(900);
        await(()->moduleCount()>before&&previous.contentIntent.cancelled,"normal notification worker must finish replacing the token/intents while the separate reply worker is blocked");
    }
    static String xmlValue(org.w3c.dom.Element parent,String name){return parent.getElementsByTagName(name).item(0).getTextContent();}

    public static void deliveryMerge()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"),draft("other").with("mergeByTalker",true));run.set(N,true);
            fallback(run,message("friend","line-1","",1,0));Notification original=current("friend");var originalKey=key(original);
            CharSequence[] originalLines=original.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            String oldToken=original.extras.getString(TOKEN);var oldIntents=new ArrayList<PendingIntent>();oldIntents.add(original.contentIntent);
            for(var a:original.actions)oldIntents.add(a.actionIntent);
            check(original.number==1&&"line-1".contentEquals(original.extras.getCharSequence(Notification.EXTRA_TEXT)),"first merged message retains plain content/count");
            check("friend".equals(original.contentIntent.intent.getStringExtra("Chat_User"))&&original.contentIntent.stack.length==2,"owned content intent targets the correct chat with its home stack");
            check((original.contentIntent.flags&PendingIntent.FLAG_IMMUTABLE)!=0,"content PendingIntent immutable");
            var read=action(original,false);var reply=action(original,true);
            check((read.actionIntent.flags&PendingIntent.FLAG_IMMUTABLE)!=0&&(reply.actionIntent.flags&PendingIntent.FLAG_MUTABLE)!=0,"read immutable and RemoteInput reply mutable");
            check(reply.remoteInputs.length==1&&INPUT.equals(reply.remoteInputs[0].key)&&reply.remoteInputs[0].freeForm,"real reply action carries exactly the intended free-form result key");
            check(reply.generatedReplies&&reply.semanticAction==Notification.Action.SEMANTIC_ACTION_REPLY,"real reply semantic/generated-reply metadata");
            for(int i=2;i<=10;i++){
                fallback(run,message("friend","line-"+i,"",1,0));Notification notice=current("friend");
                check(key(notice).equals(originalKey),"merge reuses the same platform notification ID at message "+i);
                check(notice.number==i&&("["+i+"条]line-"+i).contentEquals(notice.extras.getCharSequence(Notification.EXTRA_TEXT)),"unread count and visible prefix accumulate at "+i);
                var expected=new ArrayList<String>();for(int line=Math.max(1,i-6);line<=i;line++)expected.add("line-"+line);
                check(Arrays.stream(notice.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)).map(Object::toString).toList().equals(expected),"exact last seven lines and order at "+i);
                check(notice.style instanceof Notification.InboxStyle,"merged multi-message notification uses native InboxStyle");
                var style=(Notification.InboxStyle)notice.style;
                check(style.lines.equals(expected)&&(i+"条新消息").contentEquals(style.summary),"expanded InboxStyle agrees with compact history at "+i);
                check(!oldToken.equals(notice.extras.getString(TOKEN)),"each merged publication replaces the action token");
            }
            check(Arrays.equals(originalLines,new CharSequence[]{"line-1"}),"merging never mutates a borrowed older notification's history array");
            check(oldIntents.stream().allMatch(p->p.cancelled),"every superseded content/read/reply PendingIntent is cancelled");
            check(Arrays.stream(current("friend").actions).noneMatch(a->a.actionIntent.cancelled),"current actions remain usable after superseded intent cleanup");
            fallback(run,message("other","unrelated","",1,0));Notification other=current("other");
            check(!key(other).equals(originalKey)&&active("friend").size()==1,"different talkers never merge into one ID");
            NM.failNotify=true;
            try{fallback(run,message("friend","committed then failed","",1,0));}finally{NM.failNotify=false;}
            check(!run.errors.isEmpty(),"post-commit Binder failure is reported");
            await(()->active("friend").isEmpty(),"failed committed replacement must be retired/cancelled");
            check(current("other")==other,"publication rollback never cancels another talker's notification");
            run.errors.clear();fallback(run,message("friend","after failure","",1,0));
            check(current("friend").number==1,"failed entry releases its permit/history before a later fresh publication");run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(draft("friend"));run.set(N,true);fallback(run,message("friend","one","",1,0));fallback(run,message("friend","two","",1,0));
            var notices=active("friend");check(notices.size()==2,"merge=false keeps separate active notification IDs");
            check(notices.stream().map(n->n.number).sorted().toList().equals(List.of(1,2)),"source fallback unread count includes previous active non-merged notices");
            check(notices.stream().anyMatch(n->"[2条]two".contentEquals(n.extras.getCharSequence(Notification.EXTRA_TEXT))),"source non-merged second notice retains the unread display prefix");
            check(notices.stream().allMatch(n->n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)==null&&!(n.style instanceof Notification.InboxStyle)),"non-merged notifications do not inherit merged history or InboxStyle");run.healthy(N);
        }
        for(boolean merge:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend").with("mergeByTalker",merge));run.set(N,true);
            fallback(run,message("friend","dismissed line","",1,0));Notification dismissed=current("friend");var dismissedKey=key(dismissed);
            NM.cancel(dismissedKey.tag(),dismissedKey.id());
            fallback(run,message("friend","fresh line","",1,0));Notification fresh=current("friend");
            check(fresh.number==1&&"fresh line".contentEquals(fresh.extras.getCharSequence(Notification.EXTRA_TEXT)),"OS dismissal resets the source active-notice unread count: merge="+merge);
            if(merge)check(Arrays.equals(fresh.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES),new CharSequence[]{"fresh line"}),"merged ID reuse never resurrects dismissed history");
            receive(run,receipt(dismissed,true,"dismissed action"));check(textAttempts.isEmpty(),"the old dismissed notice token cannot send after ID reuse");run.healthy(N);
        }
        System.out.println("PASS real delivery: same/different talker IDs, merged/non-merged unread prefix, exact 7-line rolling InboxStyle, OS dismissal reset, superseded PendingIntents and committed-notify failure rollback");
    }

    public static void actionSecurity()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"),actionable("other"));run.set(N,true);
            fallback(run,message("friend","one","",1,0));Notification old=current("friend");BroadcastReceiver installed=receiver();
            for(boolean reply:new boolean[]{false,true}){
                Intent good=receipt(old,reply,"answer");var invalid=new ArrayList<Intent>();
                invalid.add(copy(good).putExtra("id",0));invalid.add(copy(good).putExtra("id",good.getIntExtra("id",0)+1));
                invalid.add(copy(good).putExtra(TALKER,"other"));invalid.add(copy(good).putExtra(TALKER,(String)null));
                invalid.add(copy(good).putExtra(TOKEN,"foreign-token"));invalid.add(copy(good).putExtra(TOKEN,(String)null));
                invalid.add(copy(good).setAction("com.nice.mm.FOREIGN_ACTION"));
                if(reply){invalid.add(receipt(old,true,null));invalid.add(receipt(old,true," \n\t "));invalid.add(receipt(old,true,"x".repeat(32769)));}
                for(Intent intent:invalid){
                    long posted=moduleCount();receive(run,intent);
                    check(readAttempts.isEmpty()&&textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"forged token/talker/id/action or invalid RemoteInput never invokes native read/send");
                    check(moduleCount()==posted&&current("friend")==old,"rejected receipt does not rewrite/cancel its notification");
                }
            }
            b41.y1.account="other-account";
            // Identity loss uninstalls the receiver; deliver already-captured callbacks to that retired instance.
            receive(installed,receipt(old,false,null));run.settle();
            check(!Context.receivers.contains(installed),"account invalidation unregisters the retired notification receiver");
            receive(installed,receipt(old,true,"wrong account"));run.settle();
            check(readAttempts.isEmpty()&&textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"valid token cannot authorize work for a different host account");
            b41.y1.account="fixture-account";
            receive(installed,receipt(old,true,"returned account stale action"));run.settle();
            check(textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"A-to-B-to-A cannot revive a previously invalidated generation's action");
            run.flush();run.errors.clear();fallback(run,message("friend","new generation after account return","",1,0));old=current("friend");installed=receiver();
            Intent staleRead=receipt(old,false,null),staleReply=receipt(old,true,"retired token");
            fallback(run,message("friend","two","",1,0));Notification latest=current("friend");
            receive(installed,staleRead);receive(installed,staleReply);run.settle();
            check(readAttempts.isEmpty()&&textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"superseded merged token is rejected for both read and reply");
            check(current("friend")==latest,"old receipts never replace the latest merged notice");run.healthy(N);
        }
        for(boolean allowRead:new boolean[]{false,true})for(boolean allowReply:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(draft("friend").with("markRead",allowRead).with("quickReply",allowReply));run.set(N,true);
            fallback(run,message("friend","permissions","",1,0));Notification notice=current("friend");
            check(notice.actions.length==(allowRead?1:0)+(allowReply?1:0),"exact per-rule read/reply action visibility");
            if(!allowRead){receive(run,forged(notice,false));check(readAttempts.isEmpty(),"knowing a visible token cannot grant disabled mark-read");}
            if(!allowReply){var intent=forged(notice,true);var results=new Bundle();results.putCharSequence(INPUT,"forged action");intent.extras.putBundle("results",results);receive(run,intent);check(textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"knowing a visible token cannot grant disabled quick reply");}
            run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(draft("friend").with("markRead",true),draft("other"));run.set(N,true);
            fallback(run,message("friend","first","",1,0));fallback(run,message("friend","second","",1,0));fallback(run,message("other","keep","",1,0));
            Notification own=active("friend").get(0),other=current("other");Intent read=receipt(own,false,null);
            receive(run,read);await(()->active("friend").isEmpty(),"successful read must cancel all owned notices only for its talker");
            check(readMarked.equals(List.of("friend"))&&conversationQueries.equals(List.of("friend")),"real QuickReadOperation makes one exact conversation query/native mark without enabling the drag feature");
            check(current("other")==other,"mark-read never calls global cancelAll or cancels an unrelated notice");
            receive(run,read);check(readAttempts.size()==1,"already-consumed read receipt cannot execute twice");run.healthy(N);
        }
        System.out.println("PASS actual receiver: token/talker/id/action/account and per-rule capability gates, invalid RemoteInput, superseded-token refusal, exact native read and talker-only cancellation");
    }

    public static void replyFailureAndLate()throws Throwable {
        plainReply();quoteReply();replyFailures();staleDuringReply();staleDuringRead();queuedStaleAction();
        for(boolean reply:new boolean[]{false,true})closedAction(reply);
        accountChangedWhileQueued();
        System.out.println("PASS actual plain/quote reply, source identity and XML escaping, false/throw/retry, stale merge/queued token, account switch and retired receiver/in-flight completion boundaries");
    }
    static void plainReply()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"),draft("other"));run.set(N,true);
            fallback(run,message("friend","original","",1,0));fallback(run,message("other","keep","",1,0));Notification other=current("other");
            Intent reply=receipt(current("friend"),true," \nanswer & <value> \t");receive(run,reply);
            check(textSent.equals(List.of(new Sent("friend","answer & <value>","fixture-account")))&&xmlAttempts.isEmpty(),"plain reply trims user input and uses the exact talker/account/native text queue");
            Notification answered=current("friend");
            check("已回复：answer & <value>".contentEquals(answered.extras.getCharSequence(Notification.EXTRA_TEXT))&&answered.onlyOnce,"successful completion updates only the owned notice silently");
            check(Arrays.equals(answered.extras.getCharSequenceArray(Notification.EXTRA_REMOTE_INPUT_HISTORY),new CharSequence[]{"answer & <value>"}),"successful remote input history reflects only the actual sent text");
            check(answered.actions.length==2,"recoverBuilder preserves read/reply actions");
            receive(run,reply);receive(run,receipt(answered,false,null));
            check(textAttempts.size()==1&&readAttempts.isEmpty()&&current("friend")==answered,"a successful reply consumes this token before its 1200ms display delay; duplicate send/read cannot start");
            run.advance(1199);check(current("friend")==answered,"successful reply remains visible before the 1200ms cleanup boundary");
            run.advance(1);await(()->active("friend").isEmpty(),"successful reply retires at its bounded completion timer");
            check(current("other")==other,"reply completion cleanup preserves unrelated notices");
            receive(run,reply);check(textAttempts.size()==1,"late duplicate reply after retirement never resends");run.healthy(N);
        }
    }
    static void quoteReply()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);
            var source=message("friend","incoming & <angle>","<msgsource><x>source</x></msgsource>",1,0);source.field_createTime=1700000000123L;
            fallback(run,source);receive(run,receipt(current("friend"),true,"answer & <new> \"quote\""));
            check(xmlSent.size()==1&&textAttempts.isEmpty(),"quote-first reply sends exactly one native XML message and no duplicate text");
            Sent sent=xmlSent.get(0);check(sent.talker().equals("friend")&&sent.account().equals("fixture-account"),"quoted native send binds talker and account");
            var factory=DocumentBuilderFactory.newInstance();factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            var root=factory.newDocumentBuilder().parse(new InputSource(new StringReader(sent.content()))).getDocumentElement();
            var app=(org.w3c.dom.Element)root.getElementsByTagName("appmsg").item(0);
            var ref=(org.w3c.dom.Element)app.getElementsByTagName("refermsg").item(0);
            check(xmlValue(app,"title").equals("answer & <new> \"quote\"")&&xmlValue(app,"type").equals("57"),"actual quote XML encodes the reply title and AppMsg type");
            check(xmlValue(ref,"svrid").equals(Long.toString(source.field_msgSvrId))&&xmlValue(ref,"fromusr").equals("friend")&&xmlValue(ref,"chatusr").equals("friend"),"quote source uses exact message/talker identities");
            check(xmlValue(ref,"content").equals(source.field_content)&&xmlValue(ref,"msgsource").equals(source.G)&&xmlValue(ref,"createtime").equals("1700000000"),"quote preserves escaped source text/metadata and normalizes milliseconds to seconds");
            check(xmlValue(root,"fromusername").equals("fixture-account")&&lookups.equals(List.of(new Lookup("friend",source.field_msgSvrId))),"quote lookup and sender identity remain account-local");run.healthy(N);
        }
        for(String mismatch:List.of("talker","local-id","server-id","missing"))try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);var source=message("friend","original","",1,0);fallback(run,source);
            if(mismatch.equals("missing"))messages.remove(source.field_msgSvrId);
            else {var foreign=new com.tencent.mm.storage.e9();foreign.field_talker=mismatch.equals("talker")?"other":"friend";foreign.field_msgId=source.field_msgId+(mismatch.equals("local-id")?1:0);foreign.field_msgSvrId=source.field_msgSvrId+(mismatch.equals("server-id")?1:0);lookupOverride=foreign;}
            receive(run,receipt(current("friend"),true,"safe fallback"));
            check(xmlAttempts.isEmpty()&&textSent.equals(List.of(new Sent("friend","safe fallback","fixture-account"))),"foreign or missing quote source falls back to text without exposing another message: "+mismatch);run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);fallback(run,message("friend","source","",1,0));xmlAccepted=false;
            receive(run,receipt(current("friend"),true,"XML rejected"));
            check(xmlAttempts.size()==1&&xmlSent.isEmpty()&&textSent.size()==1,"native XML false result falls back once to ordinary text");run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);fallback(run,message("friend","source","",1,0));Notification before=current("friend");Intent reply=receipt(before,true,"XML transport uncertain");throwXml=true;
            receive(run,reply);check(run.errors.size()==1&&xmlAttempts.size()==1&&xmlSent.isEmpty()&&textAttempts.isEmpty()&&current("friend")==before,"thrown native XML outcome is reported without speculative text resend or false acknowledgement");
            throwXml=false;run.errors.clear();receive(run,reply);check(xmlAttempts.size()==2&&xmlSent.size()==1&&textAttempts.isEmpty(),"explicit quote retry after a thrown native outcome sends once and releases the busy claim");run.healthy(N);
        }
    }
    static void replyFailures()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","source","",1,0));Intent reply=receipt(current("friend"),true,"retry");textAccepted=false;
            receive(run,reply);Notification failed=current("friend");
            check(textAttempts.size()==1&&textSent.isEmpty()&&"发送失败，请重试".contentEquals(failed.extras.getCharSequence(Notification.EXTRA_TEXT)),"native false send yields explicit failure notice, never a success acknowledgement");
            check(failed.extras.getCharSequenceArray(Notification.EXTRA_REMOTE_INPUT_HISTORY)==null,"failed send never writes successful remote-input history");
            run.advance(5000);check(current("friend")==failed&&textAttempts.size()==1,"failure remains retryable without automatic resend or success cleanup");
            textAccepted=true;receive(run,reply);check(textAttempts.size()==2&&textSent.size()==1,"explicit retry after false result releases the per-entry busy claim");run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","source","",1,0));Notification before=current("friend");Intent reply=receipt(before,true,"throw then retry");throwText=true;
            receive(run,reply);check(run.errors.size()==1&&textAttempts.size()==1&&textSent.isEmpty()&&current("friend")==before,"thrown native send is reported once without false success or automatic replay");
            throwText=false;run.errors.clear();receive(run,reply);check(textAttempts.size()==2&&textSent.size()==1,"throwing action still releases its busy claim for an explicit retry");run.healthy(N);
        }
        for(boolean throwing:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","source","",1,0));Notification before=current("friend");Intent read=receipt(before,false,null);readAccepted=false;throwRead=throwing;
            receive(run,read);check(readAttempts.size()==1&&readMarked.isEmpty()&&current("friend")==before,"failed native mark-read preserves the notice");
            check(run.errors.size()==(throwing?1:0),"native read false and thrown failures retain their distinct report semantics");
            readAccepted=true;throwRead=false;run.errors.clear();receive(run,read);await(()->active("friend").isEmpty(),"read retry must finish cleanup");
            check(readAttempts.size()==2&&readMarked.equals(List.of("friend")),"failed read releases its busy claim for an explicit retry");run.healthy(N);
        }
    }
    static void staleDuringReply()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","first","",1,0));
            Notification first=current("friend");block("text");receive(receiver(),receipt(first,true,"in flight"));awaitEntered();
            receive(receiver(),receipt(first,true,"duplicate while busy"));check(textAttempts.size()==1,"busy action claim rejects duplicate receipts before they enter the native queue");
            publishDuringBlockedReply(message("friend","new arrival","",1,0));Notification latest=current("friend");String token=latest.extras.getString(TOKEN);long posted=moduleCount();
            unblock();run.settle();check(textSent.size()==1&&moduleCount()==posted,"a previously started send may finish once but its old completion cannot repost the replacement notice");
            check(current("friend")==latest&&!first.extras.getString(TOKEN).equals(token),"new token/content survive late completion");
            run.advance(1200);check(current("friend")==latest,"old successful reply never schedules retirement of a newer token");run.healthy(N);
        }
    }
    static void staleDuringRead()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","first","",1,0));
            Notification first=current("friend");block("read");receive(receiver(),receipt(first,false,null));awaitEntered();
            publishDuringBlockedReply(message("friend","new unread arrival","",1,0));Notification latest=current("friend");long posted=moduleCount();
            unblock();run.settle();check(readMarked.equals(List.of("friend")),"an already-started native read is never replayed");
            check(current("friend")==latest&&moduleCount()==posted,"late read success cannot cancel or rewrite a new merged token's unread notification");run.healthy(N);
        }
    }
    static void queuedStaleAction()throws Throwable {
        for(boolean reply:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true),actionable("other"));run.set(N,true);
            fallback(run,message("friend","old quote target","",1,0));fallback(run,message("other","blocker","",1,0));
            Intent stale=receipt(current("friend"),reply,reply?"queued old action":null);block("text");BroadcastReceiver installed=receiver();
            receive(installed,receipt(current("other"),true,"occupy reply worker"));awaitEntered();receive(installed,stale);
            publishDuringBlockedReply(message("friend","new quote target","",1,0));Notification replacement=current("friend");
            unblock();run.settle();
            check(textAttempts.size()==1&&textSent.get(0).talker().equals("other")&&xmlAttempts.isEmpty()&&readAttempts.isEmpty(),"token superseded while queued must be revalidated before any read/send, never quote/read the newly mutable Entry");
            check(current("friend")==replacement,"rejected queued old action preserves the replacement notification");run.healthy(N);
        }
    }
    static void closedAction(boolean reply)throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","old generation","",1,0));
            Notification first=current("friend");Intent intent=receipt(first,reply,reply?"in flight before close":null);BroadcastReceiver retired=receiver();
            block(reply?"text":"read");receive(retired,intent);awaitEntered();
            run.values.put(N+".enabled",false);run.registry.apply(run.values,ENV);
            check(budget(run.services,"capabilityLeases")==1,"directory remains leased until the native action actually returns");
            int attempts=reply?textAttempts.size():readAttempts.size();receive(retired,intent);
            check((reply?textAttempts.size():readAttempts.size())==attempts,"retired receiver rejects a duplicate receipt while the old native call is still running");
            unblock();run.settle();await(()->active("friend").isEmpty(),"old generation closes its own notice after native call exits");
            check(moduleCount()==1,"closed generation cannot publish a late success or failure completion");
            check((reply?textAttempts.size():readAttempts.size())==1,"close never replays an already started native action");
            run.flush();run.errors.clear();run.set(N,true);fallback(run,message("friend","new generation","",1,0));Notification replacement=current("friend");
            receive(retired,intent);receive(run,intent);check(current("friend")==replacement&&(reply?textAttempts.size():readAttempts.size())==1,"both old and new receivers reject a previous generation's token/id");
            run.advance(1200);check(current("friend")==replacement,"retired completion/timer never cancels new generation output");run.healthy(N);
        }
    }
    static void accountChangedWhileQueued()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"),actionable("other"));run.set(N,true);
            fallback(run,message("friend","queued read","",1,0));fallback(run,message("other","blocker","",1,0));
            block("text");BroadcastReceiver installed=receiver();receive(installed,receipt(current("other"),true,"old-account native request"));awaitEntered();
            receive(installed,receipt(current("friend"),false,null));b41.y1.account="next-account";long posted=moduleCount();
            unblock();run.settle();check(readAttempts.isEmpty()&&xmlAttempts.isEmpty()&&textAttempts.size()==1,"queued work verifies account again before invoking native read/send");
            // requestReinstallation invalidates before throwing; FeatureContext.report suppresses retired-generation errors.
            check(moduleCount()==posted&&!run.current.get(N).isActive()&&"FAILED".equals(run.registry.states().get(N)),"account-invalid in-flight completion retires its generation without publishing a new acknowledgement");
            await(()->!Context.receivers.contains(installed)&&NM.active.isEmpty(),"account invalidation releases the retired receiver and its owned notifications after managed cleanup exits");
        }
    }

    public static void cleanupHandoff()throws Throwable {
        try(Run run=new Run()){
            run.rules(actionable("friend"),actionable("other"));run.set(N,true);
            fallback(run,message("friend","first","",1,0));fallback(run,message("other","second","",1,0));
            var first=receipt(current("friend"),false,null);var second=receipt(current("other"),false,null);
            block("cancel");NM.duringCancel=()->boundary("cancel");
            try {
                receive(run,first);awaitEntered();receive(run,second);
                check(readMarked.equals(List.of("friend","other"))&&NM.active.size()==2,
                        "second cancellation becomes ready after the first snapshot");
            } finally {NM.duringCancel=null;unblock();}
            await(()->NM.active.isEmpty(),"both cancellations finish without a third event");
            run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);
            fallback(run,message("friend","cancel failure","",1,0));
            var delivery=(com.nice.mm.core.lifecycle.DeferredCleanup)owned(run.current.get(N),
                    Class.forName("com.nice.mm.runtime.host.customnotification.CustomNotificationDelivery"));
            var attempts=new java.util.concurrent.atomic.AtomicInteger();
            NM.failCancel=true;NM.duringCancel=attempts::incrementAndGet;
            try {
                receive(run,receipt(current("friend"),false,null));
                await(()->!run.errors.isEmpty(),"failed cancellation reported");
                await(()->{synchronized(delivery){try{return !((boolean)field(delivery,"cleanupQueued"));}
                    catch(Exception failure){throw new AssertionError(failure);}}},"failed cancellation worker exits");
                check(!delivery.cleanupComplete()&&attempts.get()==1&&NM.active.size()==1,
                        "failed cancellation retains the notice without retrying on its own");
                run.errors.clear();
            } finally {NM.failCancel=false;NM.duringCancel=null;}
            run.stopNotifications();
            check(delivery.cleanupComplete()&&NM.active.isEmpty()&&budget(run.services,"cacheBytes")==0,
                    "explicit close retries the retained cancellation and returns its charge");
        }
        System.out.println("PASS cancellation after cleanup snapshot, failed cancellation retention and explicit retry");
    }

    public static void publicationHandoff()throws Throwable {
        for(boolean reply:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","old publication","",1,0));
            Notification before=current("friend");Intent old=receipt(before,reply,reply?"old publication action":null);BroadcastReceiver installed=receiver();
            add(run,message("friend","replacement exposed before Binder returns","",1,0));
            block("publish");NM.duringNotify=()->boundary("publish");SystemClock.advance(900);Handler.drain();awaitEntered();
            Notification exposed=current("friend");check(exposed!=before,"fixture exposes the new notification while its native notify is still in flight");
            receive(installed,old);
            run.current.get(N).submit(()->{}).get(5,TimeUnit.SECONDS);
            check(textAttempts.isEmpty()&&xmlAttempts.isEmpty()&&readAttempts.isEmpty(),"old token must be revoked before replacement Binder publication, reply="+reply);
            NM.duringNotify=null;unblock();run.settle();
            check(current("friend")==exposed,"old in-flight-publication action cannot rewrite or cancel the exposed replacement");run.healthy(N);
        }
        System.out.println("PASS notify Binder gate: exposed replacement revokes old read/reply tokens before native send/read and preserves new output");
    }
    public static void preparationLifecycle()throws Throwable {
        for(String stage:List.of("quote-lookup","read-query","voice-lookup","write-identity"))try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);
            var source=message("friend",stage.equals("voice-lookup")?"voice-file:1000:0":"old source","",stage.equals("voice-lookup")?34:1,0);
            if(stage.equals("voice-lookup"))voiceMessage=source;
            if(stage.equals("write-identity"))redPacketAlert=true;
            fallback(run,source);Notification before=current("friend");
            block(stage.equals("read-query")?"read-query":stage.equals("write-identity")?"write-identity":"lookup");receive(receiver(),receipt(before,stage.equals("quote-lookup"),"stale prepared reply"));awaitEntered();
            publishDuringBlockedReply(message("friend","new source while preparation is blocked","",1,0));Notification replacement=current("friend");
            unblock();run.settle();
            check(textAttempts.isEmpty()&&xmlAttempts.isEmpty()&&readAttempts.isEmpty()&&voiceSaved.isEmpty()&&databaseWrites.isEmpty(),"superseded token cannot cross a native mutation boundary after preparation gate: "+stage);
            if(stage.equals("voice-lookup"))check(source.field_content.equals("voice-file:1000:0"),"stale voice read never changes the borrowed message before native save");
            check(current("friend")==replacement,"stale preparation cannot rewrite/cancel new notification: "+stage);
            if(!stage.equals("quote-lookup"))check(!run.errors.isEmpty(),"read guard refusal is retained as a production error");
            run.errors.clear();run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);var source=message("friend","voice-file:1000:0","",34,0);voiceMessage=source;
            fallback(run,source);receive(run,receipt(current("friend"),false,null));await(()->active("friend").isEmpty(),"current voice read completes its own notification cleanup");
            check(voiceSaved.equals(List.of(source.field_msgId))&&source.field_content.equals("voice-file:1000:1")&&databaseWrites.equals(List.of("rconversation"))&&readMarked.equals(List.of("friend")),"unexpired source voice read actually saves its played marker and marks the conversation once");run.healthy(N);
        }
        for(boolean readyLoss:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend").with("quoteQuickReply",true));run.set(N,true);fallback(run,message("friend","old account source","",1,0));
            Notification before=current("friend");BroadcastReceiver installed=receiver();block("lookup");receive(installed,receipt(before,true,"old account reply"));awaitEntered();
            if(readyLoss)gp0.j1.ready=false;else b41.y1.account="other-account";
            receive(installed,receipt(before,false,null));
            if(readyLoss)gp0.j1.ready=true;else b41.y1.account="fixture-account";
            unblock();run.settle();receive(installed,receipt(before,true,"must remain invalid after identity returns"));run.settle();
            check(textAttempts.isEmpty()&&xmlAttempts.isEmpty()&&readAttempts.isEmpty(),"account/readiness A-to-B-to-A cannot revive old prepared or future actions: readyLoss="+readyLoss);
            run.flush();run.errors.clear();fallback(run,message("friend","new account generation source","",1,0));Notification current=current("friend");
            receive(installed,receipt(before,true,"old receiver after account reinstall"));run.settle();check(current("friend")==current&&textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"account reinstallation remains isolated from the retired receiver");run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);redPacketAlert=true;
            fallback(run,message("friend","current alert read","",1,0));receive(run,receipt(current("friend"),false,null));
            await(()->active("friend").isEmpty(),"current alert read completes its own notification cleanup");
            check(databaseWrites.equals(List.of("rconversation"))&&readMarked.equals(List.of("friend")),"unexpired alert read still clears the exact conversation and invokes native mark-read once");run.healthy(N);
        }
        senderPreparation();
        System.out.println("PASS preparation gates: quote lookup, conversation query, lazy write identity, voice lookup/save, sender construction/parse/identity/queue, current reads and account/readiness generation invalidation");
    }
    static void senderPreparation()throws Throwable {
        for(String stage:List.of("text-prepare","network-queue","xml-parse","xml-identity"))for(String change:List.of("token","account","close"))try(Run run=new Run()){
            boolean quote=stage.startsWith("xml-");
            run.rules(actionable("friend").with("quoteQuickReply",quote));run.set(N,true);
            fallback(run,message("friend","source before sender preparation","",1,0));
            Notification before=current("friend");Notification replacement=null;
            block(stage);receive(receiver(),receipt(before,true,"reply prepared under old authority"));awaitEntered();
            try {
                check(textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"sender preparation gate precedes actual native dispatch: "+stage);
                if(change.equals("token")){
                    publishDuringBlockedReply(message("friend","replacement while sender prepares","",1,0));replacement=current("friend");
                }else if(change.equals("account"))b41.y1.account="other-account";
                else {run.values.put(N+".enabled",false);run.registry.apply(run.values,ENV);}
            }finally{unblock();}
            run.settle();
            check(textAttempts.isEmpty()&&xmlAttempts.isEmpty(),"expired "+change+" cannot start native dispatch after "+stage);
            if(replacement!=null)check(current("friend")==replacement,"old sender completion cannot rewrite a replacement after "+stage);
            if(change.equals("account"))b41.y1.account="fixture-account";
            run.errors.clear();
        }
        System.out.println("PASS sender preparation authority: text request construction, queue resolution, XML parse and XML identity each reject superseded token, changed account and closed generation before native dispatch");
    }
    public static void acknowledgementFailures()throws Throwable {
        for(boolean committedFailure:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(actionable("friend"));run.set(N,true);fallback(run,message("friend","send before acknowledgement failure","",1,0));
            Notification before=current("friend");Intent reply=receipt(before,true,"sent exactly once");
            if(committedFailure)NM.failNotify=true;else Handler.rejecting=true;
            receive(run,reply);NM.failNotify=false;Handler.rejecting=false;
            await(()->active("friend").isEmpty(),"successful send with failed acknowledgement/timer must release its own action notice");
            receive(run,reply);check(textSent.size()==1&&textAttempts.size()==1,"failed success acknowledgement never leaves an action that can resend");
            if(committedFailure)check(!run.errors.isEmpty(),"post-commit acknowledgement Binder failure is reported");
            run.errors.clear();fallback(run,message("friend","fresh token after acknowledgement failure","",1,0));Notification fresh=current("friend");
            receive(run,receipt(fresh,true,"new token works"));check(textSent.size()==2,"new notification token restores reply capability after previous success cleanup");run.healthy(N);
        }
        System.out.println("PASS successful-send acknowledgement failure/timer refusal: no duplicate sends, current-only cancellation, debt release and fresh-token recovery");
    }

    public static void filterSourceBoundaries()throws Throwable {
        record Case(String label,String body,String source,String memberField,String memberValue,boolean blockAll,boolean blockMe,boolean nativeAllowed,boolean fallbackAllowed){}
        List<Case> cases=List.of(
            new Case("only-members","bob:\nmessage","","onlyMembers","alice",false,false,true,false),
            new Case("blocked-member","bob:\nmessage","","blockMembers","bob",false,false,true,false),
            new Case("ordinary-at-all","bob:\nmessage","<msgsource><atuserlist>notify@all</atuserlist></msgsource>","onlyMembers","",true,false,false,false),
            new Case("at-me","bob:\nmessage","<msgsource><atuserlist>fixture-account</atuserlist></msgsource>","onlyMembers","",false,true,false,false),
            new Case("announcement-all","bob:\nannouncement","<msgsource><atuserlist>announcement@all</atuserlist></msgsource>","onlyMembers","",true,true,true,true));
        for(Case sample:cases)for(boolean nativePath:new boolean[]{false,true})try(Run run=new Run()){
            run.rules(draft("room@chatroom").with(sample.memberField(),sample.memberValue()).with("blockAtAll",sample.blockAll()).with("blockAtMe",sample.blockMe()));run.set(N,true);
            var message=message("room@chatroom",sample.body(),sample.source(),1,0);Notification borrowed=null;
            if(nativePath){add(run,message);borrowed=nativeNotice(run,message,message.field_msgSvrId);run.advance(900);}else fallback(run,message);
            boolean expected=nativePath?sample.nativeAllowed():sample.fallbackAllowed();
            check(moduleCount()==(expected?1:0),"preserve source-specific nativeMentionFiltered versus fallbackFiltered behavior: "+sample.label()+" native="+nativePath);
            if(nativePath)check(!NotificationManager.delivered.contains(borrowed),"prepared native mention/member case must be deliberately consumed/replaced without duplicate native delivery");
            run.healthy(N);
        }
        try(Run run=new Run()){
            run.rules(draft("room@chatroom").with("blockAtAll",true));run.set(N,true);var message=message("room@chatroom","bob:\nmessage","",1,0);
            Notification borrowed=nativeNotice(run,message,message.field_msgSvrId);
            check(moduleCount()==0&&NotificationManager.delivered.contains(borrowed),"missing prepared mention decision preserves native notification synchronously");run.healthy(N);
        }
        System.out.println("PASS source boundaries: member filters affect fallback only, @all/@me affect both prepared paths, announcement remains distinct and missing decision preserves native");
    }
}
