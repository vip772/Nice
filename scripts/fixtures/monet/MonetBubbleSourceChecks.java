package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.*;
import android.view.*;
import com.nice.mm.core.feature.*;
import com.tencent.mm.ui.widget.MMNeat7extView;
import fixture.XmlBubbleAttributes;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Regression constraints derived from PID25012/PID23503; Android/ART/pixels are not simulated evidence. */
public final class MonetBubbleSourceChecks {
    private static final int BODY = 0x7f0a0f77, IN = 0x7f0804b5, OUT = 0x7f08053c;
    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }
    private static StateListDrawable selector(String label) {
        var d = new StateListDrawable();d.addState(new int[0], new NinePatchDrawable(label));return d;
    }
    private static ViewGroup chat(MonetRuntimeChecks.Case c) {
        var chat = new ViewGroup(c.activity);chat.setId(0x7f0a0f67);c.root.addView(chat);return chat;
    }
    private static MMNeat7extView xml(MonetRuntimeChecks.Case c, int id, int bodyId, Drawable drawable) {
        return new MMNeat7extView(c.activity,new XmlBubbleAttributes(id,bodyId,drawable));
    }
    private static void tinted(View v, MonetPalette.Role role, String message) {
        var tint = v.getBackground().getTintList();
        check(tint != null && tint.getDefaultColor() == MonetPalette.custom(0xff6750a4,false).color(role),message);
    }
    public static void main(String[] args) throws Throwable {
        if (args.length == 0 || args[0].equals("xml")) xmlAndBoundaries();
        if (args.length == 0 || args[0].equals("transition")) cachedTransitionAndNativeWrite();
        if (args.length == 0 || args[0].equals("bounds")) boundsAndClose();
        System.out.println("PASS bubble-source regressions on real production owner, explicit host/Android doubles; device fix acceptance remains pending");
    }
    private static void xmlAndBoundaries() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);c.enable();
            int loads=c.app.getResources().drawableLoads;
            var incoming=xml(c,IN,BODY,selector("xml-not-preloaded-incoming"));
            var outgoing=xml(c,OUT,BODY,selector("xml-not-preloaded-outgoing"));
            check(c.app.getResources().drawableLoads==loads,"constructor success observation does not decode resources");
            chat.addView(incoming);chat.addView(outgoing);c.pump();
            tinted(incoming,MonetPalette.Role.BUBBLE_INCOMING,"search XML incoming source must authorize its actual patch, not preloaded X2C objects");
            tinted(outgoing,MonetPalette.Role.BUBBLE_OUTGOING,"search XML outgoing source must authorize its actual patch");
            var arbitrary=xml(c,0x7f080999,BODY,selector("unknown-resource"));chat.addView(arbitrary);
            var wrongId=xml(c,IN,123,selector("wrong-id"));chat.addView(wrongId);
            var mixed=selector("known-default");mixed.addState(new int[]{16842919},new NinePatchDrawable("unknown-pressed"));
            var unsafe=xml(c,IN,BODY,mixed);chat.addView(unsafe);
            var outside=xml(c,IN,BODY,selector("outside-chat"));c.root.addView(outside);
            var filteredSource=selector("native-filter");filteredSource.setColorFilter(new android.graphics.PorterDuffColorFilter(0xff123456,android.graphics.PorterDuff.Mode.SRC_IN));
            var filtered=xml(c,IN,BODY,filteredSource);chat.addView(filtered);c.pump();
            for(View v:List.of(arbitrary,wrongId,unsafe,outside,filtered))check(v.getBackground().getTintList()==null,"unknown ID, foreign ancestry, selector states or native filters cannot borrow bubble provenance");
            var conflictingPatch = new NinePatchDrawable("conflicting-resource-semantics");
            var first = xml(c,IN,BODY,conflictingPatch);
            var second = xml(c,OUT,BODY,conflictingPatch.getConstantState().newDrawable(c.app.getResources()));
            chat.addView(first);chat.addView(second);c.pump();
            check(first.getBackground().getTintList()==null && second.getBackground().getTintList()==null,
                    "a patch with conflicting native resource roles stays unknown");
            var nativeReplacement=selector("unrelated-later-write");incoming.setBackground(nativeReplacement);c.pump();
            check(incoming.getBackground()==nativeReplacement,"source registration must not authorize an unrelated later drawable");
            c.disable();check(outgoing.getBackground().getTintList()==null,"close restores XML source without tint");
            c.enable();c.disable();
        }
        System.out.println("PASS XML exact sources, unrelated resource/body/ancestor/selector/filter rejection, late native replacement and close");
    }
    private static void cachedTransitionAndNativeWrite() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);
            var old=c.app.getResources().getDrawable(IN);var cached=new MMNeat7extView(c.activity);
            cached.setId(BODY);cached.setBackground(old);chat.addView(cached);c.enable();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"normal pre-float control");
            c.app.stop(c.activity);c.pump();
            c.app.getResources().drawable(IN,selector("new-template-after-float"));
            c.app.getResources().drawable(0x7f080460,new NinePatchDrawable("new-direct-after-float"));
            c.activity.nativeWindowChange=()->{};
            c.app.activityMultiWindow(c.activity,true);c.app.start(c.activity);c.app.resume(c.activity);c.pump();
            cached.setBackground(old.getConstantState().newDrawable(c.app.getResources()));c.pump();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"old cached patch survives resource-template replacement and native ConstantState clone");
            c.app.stop(c.activity);c.pump();c.app.activityMultiWindow(c.activity,false);c.app.start(c.activity);c.app.resume(c.activity);c.pump();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"fullscreen restore keeps provenance");
            var programmatic=new MMNeat7extView(c.activity);programmatic.setId(BODY);chat.addView(programmatic);
            c.app.getResources().drawable(OUT,selector("late-native-resource-not-in-template"));programmatic.setBackgroundResource(OUT);c.pump();
            tinted(programmatic,MonetPalette.Role.BUBBLE_OUTGOING,"native setBackgroundResource source uses existing success hook");
            c.disable();check(cached.getBackground().getTintList()==null && programmatic.getBackground().getTintList()==null,"both paths restore original untinted backgrounds");
        }
        System.out.println("PASS cached patch provenance across template replacement, native cloning/fullscreen and successful resource writes");
    }
    private static void boundsAndClose() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);c.enable();
            Field installed=MonetServices.class.getDeclaredField("installed");installed.setAccessible(true);
            Object owner=installed.get(null);Field roles=MonetServices.class.getDeclaredField("bubblePatchRoles");roles.setAccessible(true);
            Field bytes=MonetServices.class.getDeclaredField("BUBBLE_SOURCE_BYTES");bytes.setAccessible(true);
            List<MMNeat7extView> held=new ArrayList<>();
            for(int i=0;i<2100;i++)held.add(xml(c,IN,BODY,selector("source-"+i)));
            check(c.resources.cacheBytes.used()>=bytes.getInt(null),"real sources charge fixed weak index reservation inside existing quota");
            check(((Map<?,?>)roles.get(owner)).size()==2048,"weak provenance index hard cap");
            c.disable();check(((Map<?,?>)roles.get(owner)).isEmpty(),"close clears sources");
            check(c.resources.cacheBytes.used()==0,"close releases index reservation");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);
            AutoCloseable budget=c.resources.cacheBytes.reserve("monet_color",c.resources.definition.budget().cacheBytes());
            try {
                c.enable();
                check(c.registry.states().get("monet_color").equals("ENABLED"),"cache pressure cannot fail source hook installation");
                var refused=xml(c,IN,BODY,selector("budget-refused-source"));chat.addView(refused);c.pump();
                check(refused.getBackground().getTintList()==null,"source refusal never colors unowned drawable");
            } finally { budget.close(); }
            c.app.resume(c.activity);c.pump();
            var retry=xml(c,OUT,BODY,selector("fresh-source-after-release"));chat.addView(retry);c.pump();
            tinted(retry,MonetPalette.Role.BUBBLE_OUTGOING,"later native input retries source reservation after pressure releases");
            c.disable();check(c.resources.cacheBytes.used()==0,"retry source charge released on close");
        }
        System.out.println("PASS 2048 weak source bound, declared cache charge, refusal/retry and close release");
    }
}
