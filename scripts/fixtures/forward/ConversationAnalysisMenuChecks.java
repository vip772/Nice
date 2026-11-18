package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.*;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.conversationanalysis.ConversationAnalysisFeature;
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisRuntimeConfig;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual feature/context/RuntimeServices/menu installer; Android/native/database bodies are fixtures. */
public final class ConversationAnalysisMenuChecks {
    private static final int ANALYSIS = 0x4843414f;
    public static class Wrapper { public final com.tencent.mm.storage.AnalysisInheritedMessage nativeMessage = new com.tencent.mm.storage.AnalysisInheritedMessage(); }
    private static void enableAnalysis(Session session, boolean enabled) throws Exception {
        Bundle config = new Bundle(); config.putBoolean(ConversationAnalysisSettings.ENABLED.id(), enabled);
        ConversationAnalysisRuntimeConfig.configure(config);
        session.values.put(ConversationAnalysisSettings.ENABLED.id(), enabled);
        session.apply(); session.await();
    }
    public static void main(String[] args) throws Throwable {
        for (boolean analysisFirst : new boolean[]{false,true}) for (boolean analysisCloses : new boolean[]{false,true}) {
            try (var session = new Session(true)) {
                var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ConversationAnalysisSettings.ID)).findFirst().orElseThrow();
                session.registry.register(definition, c -> ConversationAnalysisFeature.install(c, session.app));
                if (analysisFirst) enableAnalysis(session, true); else session.enable();
                if (analysisFirst) session.enable(); else enableAnalysis(session, true);
                session.healthy();
                check(session.registry.states().get(ConversationAnalysisSettings.ID).equals("ENABLED"), "Analysis installer enabled");
                var menu = new kj5.i4(new Activity());
                var row = new View(new Activity());
                var wrapper = new Wrapper(); wrapper.nativeMessage.field_talker = "room@chatroom";
                wrapper.nativeMessage.field_msgId = 10; wrapper.nativeMessage.field_type = 1;
                row.setTag(wrapper);
                AtomicInteger nativeCreates = new AtomicInteger();
                onUi(() -> dispatch(create(), new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, a -> {nativeCreates.incrementAndGet(); return null;}));
                check(nativeCreates.get()==1 && menu.findItem(ANALYSIS)!=null && menu.findItem(0x48434657)!=null, "Both actual feature entries, inherited field and wrapper");
                var oldItem = menu.findItem(ANALYSIS);
                AtomicInteger nativeClicks = new AtomicInteger();
                onUi(() -> dispatch(click(), new com.tencent.mm.ui.chatting.viewitems.r0(), new Object[]{item(2),0}, a -> {nativeClicks.incrementAndGet(); return null;}));
                check(nativeClicks.get()==1, "Native unrelated click retained");
                // Queued UI work must not open a dialog after the owning generation closes.
                onUi(() -> dispatch(click(), new com.tencent.mm.ui.chatting.viewitems.r0(), new Object[]{oldItem,0}, a -> {throw new AssertionError("Analysis click reached native");}));
                if (analysisCloses) enableAnalysis(session, false);
                else { session.values.put(MessageForwardSettings.CHAT_ENABLED.id(), false);session.apply();session.await(); }
                if (analysisCloses) Handler.drain();
                menu.clear();
                onUi(() -> dispatch(create(), new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{menu,row,null},a->null));
                check((menu.findItem(ANALYSIS)!=null)==!analysisCloses,"Independent analysis survival");
                check((menu.findItem(0x48434657)!=null)==analysisCloses,"Independent forward survival");
                enableAnalysis(session, false); Handler.drain();
                for (int cycle=0;cycle<20;cycle++) {
                    enableAnalysis(session,true); menu.clear();
                    onUi(() -> dispatch(create(),new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{menu,row,null},a->null));
                    check(menu.findItem(ANALYSIS)!=null,"Reopened analysis entry");
                    enableAnalysis(session,false); Handler.drain();
                }
            }
        }
        System.out.println("PASS actual analysis installer and N-forward: both enable/close orders, inherited message fields/wrapper, native once, independent survivor, queued-close guard and 80 reopen cycles; platform/database doubles, no ART/UI acceptance");
    }
}
